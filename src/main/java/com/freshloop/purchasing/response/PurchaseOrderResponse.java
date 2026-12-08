package com.freshloop.purchasing.response;

import com.freshloop.purchasing.entity.PurchaseOrder;
import java.time.Instant;
import java.util.UUID;

public record PurchaseOrderResponse(UUID id, String reference, UUID productId, UUID supplierId,
        String productName, String sku, String unit, String supplierName,
        long orderedQuantity, long receivedQuantity, long remainingQuantity, String status, Instant createdAt,
        Long version, Long cancelledQuantity, String cancellationReason, UUID cancelledBy, String cancelledByLabel, Instant cancelledAt) {
    public PurchaseOrderResponse {
        // Responses saved before V016 do not have these fields; preserve their retry compatibility.
        version = version == null ? 0L : version;
        cancelledQuantity = cancelledQuantity == null ? 0L : cancelledQuantity;
    }
    public static PurchaseOrderResponse from(PurchaseOrder order) {
        return from(order, null);
    }
    public static PurchaseOrderResponse from(PurchaseOrder order, String cancelledByLabel) {
        long remaining = order.getOrderedQuantity() - order.getReceivedQuantity() - order.getCancelledQuantity();
        return new PurchaseOrderResponse(order.getId(), order.getReference(), order.getProductId(), order.getSupplierId(),
                order.getProductName(), order.getSku(), order.getUnit(), order.getSupplierName(),
                order.getOrderedQuantity(), order.getReceivedQuantity(), remaining,
                order.getCancelledAt() != null ? "CANCELLED" : remaining == 0 ? "RECEIVED" : order.getReceivedQuantity() == 0 ? "OPEN" : "PARTIALLY_RECEIVED",
                order.getCreatedAt(), order.getVersion(), order.getCancelledQuantity(), order.getCancellationReason(),
                order.getCancelledBy(), cancelledByLabel, order.getCancelledAt());
    }
}
