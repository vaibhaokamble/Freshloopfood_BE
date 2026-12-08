package com.freshloop.inventory.response;

import com.freshloop.inventory.entity.StockCount;
import java.time.Instant;
import java.util.UUID;

public record StockCountResponse(UUID id, UUID batchId, long previousQuantity, long countedQuantity,
        long delta, String reason, String actorLabel, Instant createdAt, long batchVersion) {
    public static StockCountResponse from(StockCount count, String actorLabel) {
        return new StockCountResponse(count.getId(), count.getBatchId(), count.getPreviousQuantity(),
                count.getCountedQuantity(), count.getDelta(), count.getReason(), actorLabel,
                count.getCreatedAt(), count.getBatchVersion());
    }
}
