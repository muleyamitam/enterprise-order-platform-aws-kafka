package com.enterprise.order.kafka;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class TenantPartitionKeyResolver {

    // Maps heavy tenant IDs to their allocated shard count (e.g., {"acme-corp": 4})
    private final Map<String, Integer> heavyTenantShards;

    public TenantPartitionKeyResolver(
            @Value("#{${app.kafka.heavy-tenant-shards:{}}}") Map<String, Integer> heavyTenantShards) {
        this.heavyTenantShards = heavyTenantShards;
    }

    public String resolvePartitionKey(String tenantId, String orderId) {
        Integer shardCount = heavyTenantShards.get(tenantId);
        if (shardCount == null || shardCount <= 1) {
            // Standard tenant: single key preserves strict FIFO ordering per tenant
            return tenantId;
        }
        // Heavy tenant: salt key across N virtual shards to prevent hot partitions
        int shard = ThreadLocalRandom.current().nextInt(shardCount);
        return tenantId + "-shard-" + shard;
    }
}
