package com.freshloop.inventory.response;

import com.freshloop.inventory.entity.InventoryBatch;
import com.freshloop.inventory.entity.Receipt;
import java.time.Instant;
import java.time.LocalDate;

public record ReceiptResponse(String receiptId, String batchId, String productId, String supplierId,
        String batchCode, long quantity, long availableQuantity, String unitCost,
        LocalDate receivedOn, LocalDate expiresOn, Instant createdAt, String createdBy, String actorLabel, String purchaseOrderId) {
    public static ReceiptResponse from(Receipt receipt, InventoryBatch batch, String actorLabel) {
        return new ReceiptResponse(receipt.getId().toString(), batch.getId().toString(),
                receipt.getProductId().toString(), receipt.getSupplierId().toString(), receipt.getBatchCode(),
                receipt.getQuantity(), batch.getReceivedQuantity(), receipt.getUnitCost().toPlainString(),
                receipt.getReceivedOn(), receipt.getExpiresOn(), receipt.getCreatedAt(),
                receipt.getCreatedBy().toString(), actorLabel,
                receipt.getPurchaseOrderId() == null ? null : receipt.getPurchaseOrderId().toString());
    }
}
