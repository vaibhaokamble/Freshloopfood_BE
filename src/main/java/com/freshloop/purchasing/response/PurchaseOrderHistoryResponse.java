package com.freshloop.purchasing.response;

import com.freshloop.inventory.repository.ReceiptRepository.OrderDelivery;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record PurchaseOrderHistoryResponse(PurchaseOrderResponse order, List<Delivery> items,
        int page, int size, long totalElements, int totalPages) {
    public record Delivery(UUID receiptId, UUID batchId, String batchCode, long quantity,
            String unitCost, String totalCost, LocalDate receivedOn, LocalDate expiresOn, Instant createdAt, String actorLabel) {
        public static Delivery from(OrderDelivery row) {
            String actor = row.getActorUsername();
            return new Delivery(row.getReceiptId(), row.getBatchId(), row.getBatchCode(), row.getQuantity(),
                    row.getUnitCost().toPlainString(), row.getUnitCost().multiply(BigDecimal.valueOf(row.getQuantity())).toPlainString(),
                    row.getReceivedOn(), row.getExpiresOn(), row.getCreatedAt(),
                    actor.startsWith("local-development-") ? "Local development" : actor);
        }
    }
}
