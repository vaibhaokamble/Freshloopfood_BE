package com.freshloop.inventory.response;

import com.freshloop.inventory.entity.SupplierReturn;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record SupplierReturnResponse(UUID id, UUID batchId, UUID receiptId, UUID supplierId,
        UUID purchaseOrderId, long quantity, long delta, String unitCost, String totalCost, String reason,
        String actorLabel, Instant createdAt, long batchVersion) {
    public static SupplierReturnResponse from(SupplierReturn value, String actorLabel) {
        return new SupplierReturnResponse(value.getId(), value.getBatchId(), value.getReceiptId(), value.getSupplierId(),
                value.getPurchaseOrderId(), value.getQuantity(), -value.getQuantity(), value.getUnitCost().toPlainString(),
                value.getUnitCost().multiply(BigDecimal.valueOf(value.getQuantity())).toPlainString(),
                value.getReason(), actorLabel, value.getCreatedAt(), value.getBatchVersion());
    }
}
