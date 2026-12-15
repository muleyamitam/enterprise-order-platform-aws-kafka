package com.enterprise.order.scheduler;

import com.enterprise.order.entity.OutboxEvent;
import com.enterprise.order.kafka.TenantPartitionKeyResolver;
import com.enterprise.order.repository.OutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelayScheduler {

    private static final String ORDER_EVENTS_TOPIC = "order.events.v1";

    private final OutboxEventRepository outboxRepository;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TenantPartitionKeyResolver keyResolver;

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:250}")
    @Transactional
    public void relayPendingEvents() {
        List<OutboxEvent> batch = outboxRepository.lockNextPendingBatch(100);
        if (batch.isEmpty()) {
            return;
        }

        List<CompletableFuture<Void>> futures = batch.stream()
                .map(this::sendSingleEvent)
                .toList();

        // Block until all broker ACKs complete BEFORE the DB transaction commits
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .orTimeout(10, TimeUnit.SECONDS)
                .join();
    }

    private CompletableFuture<Void> sendSingleEvent(OutboxEvent event) {
        String partitionKey = keyResolver.resolvePartitionKey(
                event.getTenantId(), event.getAggregateId());

        return kafkaTemplate.send(ORDER_EVENTS_TOPIC, partitionKey, event.getPayload())
                .thenAccept(result -> {
                    event.setStatus("PUBLISHED");
                    event.setPublishedAt(Instant.now());
                })
                .exceptionally(ex -> {
                    log.error("Failed to publish outbox event id={}", event.getId(), ex);
                    event.setRetryCount(event.getRetryCount() + 1);
                    if (event.getRetryCount() >= 5) {
                        event.setStatus("FAILED");
                    }
                    return null;
                });
    }
}
