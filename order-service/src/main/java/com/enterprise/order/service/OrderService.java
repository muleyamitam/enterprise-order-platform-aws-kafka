package com.enterprise.order.service;

import com.enterprise.order.entity.Order;
import com.enterprise.order.entity.OutboxEvent;
import com.enterprise.order.repository.OrderRepository;
import com.enterprise.order.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class OrderService {

    private final OrderRepository orderRepository;
    private final OutboxEventRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public Order createOrder(String tenantId, String customerId, BigDecimal totalAmount) {
        UUID orderId = UUID.randomUUID();
        Instant now = Instant.now();

        Order order = Order.builder()
                .id(orderId)
                .tenantId(tenantId)
                .customerId(customerId)
                .totalAmount(totalAmount)
                .status("CREATED")
                .createdAt(now)
                .build();
        orderRepository.save(order);

        UUID eventId = UUID.randomUUID();
        String payload = serializeEvent(eventId, order);

        OutboxEvent outboxEvent = OutboxEvent.builder()
                .id(eventId)
                .aggregateType("ORDER")
                .aggregateId(orderId.toString())
                .eventType("ORDER_CREATED")
                .tenantId(tenantId)
                .payload(payload)
                .createdAt(now)
                .build();
        outboxRepository.save(outboxEvent);

        return order;
    }

    private String serializeEvent(UUID eventId, Order order) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "eventId", eventId.toString(),
                    "eventType", "ORDER_CREATED",
                    "orderId", order.getId().toString(),
                    "tenantId", order.getTenantId(),
                    "customerId", order.getCustomerId(),
                    "totalAmount", order.getTotalAmount(),
                    "occurredAt", order.getCreatedAt().toString()
            ));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize OrderCreatedEvent", e);
        }
    }
}
