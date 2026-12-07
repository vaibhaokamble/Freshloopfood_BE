package com.freshloop.sales.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.freshloop.sales.entity.Sale;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.domain.Page;

public record SalePageResponse(List<SaleSummaryResponse> items, int page, int size, long totalElements, int totalPages) {
    public record SaleSummaryResponse(String id, String productId, String productName,
            @JsonProperty("sku") String stockKeepingUnit, String unit, long quantity,
            String unitPrice, String total, Instant createdAt, String actorLabel) {
        static SaleSummaryResponse from(Sale sale, String actorLabel) {
            return new SaleSummaryResponse(sale.getId().toString(), sale.getProductId().toString(), sale.getProductName(),
                    sale.getStockKeepingUnit(), sale.getUnit(), sale.getQuantity(), sale.getUnitPrice().toPlainString(),
                    sale.getTotal().toPlainString(), sale.getCreatedAt(), actorLabel);
        }
    }
    public static SalePageResponse from(Page<Sale> sales, Function<UUID, String> actorLabel) {
        return new SalePageResponse(sales.getContent().stream().map(sale ->
                SaleSummaryResponse.from(sale, actorLabel.apply(sale.getCreatedBy()))).toList(),
                sales.getNumber(), sales.getSize(), sales.getTotalElements(), sales.getTotalPages());
    }
}
