package com.freshloop.sales.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.freshloop.sales.entity.Sale;
import java.time.Instant;
import java.util.List;
import org.springframework.data.domain.Page;

public record SalePageResponse(List<SaleSummaryResponse> items, int page, int size, long totalElements, int totalPages) {
    public record SaleSummaryResponse(String id, String productId, String productName,
            @JsonProperty("sku") String stockKeepingUnit, String unit, long quantity,
            String unitPrice, String total, Instant createdAt, String actorLabel) {
        static SaleSummaryResponse from(Sale sale) {
            return new SaleSummaryResponse(sale.getId().toString(), sale.getProductId().toString(), sale.getProductName(),
                    sale.getStockKeepingUnit(), sale.getUnit(), sale.getQuantity(), sale.getUnitPrice().toPlainString(),
                    sale.getTotal().toPlainString(), sale.getCreatedAt(), "Local development");
        }
    }
    public static SalePageResponse from(Page<Sale> sales) {
        return new SalePageResponse(sales.getContent().stream().map(SaleSummaryResponse::from).toList(),
                sales.getNumber(), sales.getSize(), sales.getTotalElements(), sales.getTotalPages());
    }
}
