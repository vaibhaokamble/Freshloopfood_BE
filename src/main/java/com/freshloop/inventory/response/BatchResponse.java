package com.freshloop.inventory.response;

import com.freshloop.inventory.entity.InventoryBatch;
import java.time.Instant;
import java.time.LocalDate;

public record BatchResponse(String id, String productId, String productName, String sku, String unit,
        String receiptId, String supplierName, String batchCode, long receivedQuantity,
        long availableQuantity, String unitCost, LocalDate receivedOn, LocalDate expiresOn,
        String status, String eligibility, long version, Instant createdAt) {
    public BatchResponse withoutCost() {
        return new BatchResponse(id, productId, productName, sku, unit, receiptId, supplierName, batchCode,
                receivedQuantity, availableQuantity, null, receivedOn, expiresOn, status, eligibility, version, createdAt);
    }
    public static BatchResponse from(InventoryBatch batch, LocalDate today) {
        String eligibility = "ELIGIBLE";
        if (!batch.getProduct().isActive()) eligibility = "PRODUCT_INACTIVE";
        else if (!"ACTIVE".equals(batch.getStatus())) eligibility = "BLOCKED";
        else if (!batch.getExpiresOn().isAfter(today)) eligibility = "DATE_INELIGIBLE";
        else if (batch.getAvailableQuantity() == 0) eligibility = "EMPTY";
        return new BatchResponse(batch.getId().toString(), batch.getProductId().toString(),
                batch.getProduct().getName(), batch.getProduct().getStockKeepingUnit(), batch.getProduct().getUnit(),
                batch.getReceiptId().toString(), batch.getReceipt().getSupplier().getName(),
                batch.getBatchCode(), batch.getReceivedQuantity(), batch.getAvailableQuantity(),
                batch.getUnitCost().toPlainString(), batch.getReceivedOn(), batch.getExpiresOn(),
                batch.getStatus(), eligibility, batch.getVersion(), batch.getReceipt().getCreatedAt());
    }
}
