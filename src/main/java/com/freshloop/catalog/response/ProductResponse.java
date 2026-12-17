package com.freshloop.catalog.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.freshloop.catalog.entity.Product;
import java.time.Instant;
import java.time.LocalDate;

public record ProductResponse(String id, @JsonProperty("sku") String stockKeepingUnit,
        String name, String unit, String sellingPrice, boolean active, long reorderPoint,
        String preferredSupplierId, long defaultOrderQuantity,
        LocalDate observationStartDate, long version, Instant createdAt, Instant updatedAt,
        String imageUrl) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(product.getId().toString(), product.getStockKeepingUnit(),
                product.getName(), product.getUnit(), product.getSellingPrice().toPlainString(),
                product.isActive(), product.getReorderPoint(),
                product.getPreferredSupplierId() == null ? null : product.getPreferredSupplierId().toString(),
                product.getDefaultOrderQuantity(), product.getObservationStartDate(), product.getVersion(),
                product.getCreatedAt(), product.getUpdatedAt(),
                product.getImageVersion() == 0 ? null : "/api/v1/products/" + product.getId()
                        + "/image?v=" + product.getImageVersion());
    }
}
