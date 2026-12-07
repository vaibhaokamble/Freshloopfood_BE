package com.freshloop.sales.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.freshloop.sales.entity.Sale;
import java.time.Instant;
import java.util.List;

public record SaleResponse(String id, String productId, String productName,
        @JsonProperty("sku") String stockKeepingUnit, String unit, long quantity, String unitPrice,
        String total, List<AllocationResponse> allocations, Instant createdAt, String createdBy, String actorLabel) {
    public record AllocationResponse(String batchId, String batchCode, long quantity) {}
    public static SaleResponse from(Sale sale, List<AllocationResponse> allocations, String actorLabel) {
        return new SaleResponse(sale.getId().toString(), sale.getProductId().toString(), sale.getProductName(),
                sale.getStockKeepingUnit(), sale.getUnit(), sale.getQuantity(), sale.getUnitPrice().toPlainString(),
                sale.getTotal().toPlainString(), allocations, sale.getCreatedAt(), sale.getCreatedBy().toString(), actorLabel);
    }
}
