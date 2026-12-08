package com.freshloop.catalog.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;
import java.util.UUID;

public record CreateProductRequest(
        @JsonProperty("sku") @NotBlank(message = "SKU is required.")
        @Size(max = 40, message = "SKU must be at most 40 characters.") String stockKeepingUnit,
        @NotBlank(message = "Product name is required.")
        @Size(max = 120, message = "Product name must be at most 120 characters.") String name,
        @NotBlank(message = "Unit is required.")
        @Pattern(regexp = "(?s).*\\p{L}.*", message = "Enter a unit of measure such as packet, bottle or kg, not a stock quantity.")
        @Size(max = 30, message = "Unit must be at most 30 characters.") String unit,
        @NotBlank(message = "Selling price is required.")
        @Pattern(regexp = "[0-9]{1,12}(?:\\.[0-9]{1,2})?",
                message = "Selling price must contain at most 12 whole digits and two decimal places.")
        @DecimalMin(value = "0.01", message = "Selling price must be at least 0.01.") String sellingPrice,
        @Min(value = 0, message = "Reorder point cannot be negative.")
        @Max(value = 1000000, message = "Reorder point must be at most 1,000,000.") Long reorderPoint,
        UUID preferredSupplierId,
        @Min(value = 1, message = "Default order quantity must be at least 1.")
        @Max(value = 1000000, message = "Default order quantity must be at most 1,000,000.") Long defaultOrderQuantity) {

    public CreateProductRequest(String stockKeepingUnit, String name, String unit, String sellingPrice) {
        this(stockKeepingUnit, name, unit, sellingPrice, 0L, null, 1L);
    }

    public CreateProductRequest(String stockKeepingUnit, String name, String unit, String sellingPrice,
            Long reorderPoint) {
        this(stockKeepingUnit, name, unit, sellingPrice, reorderPoint, null, 1L);
    }

    public CreateProductRequest {
        if (stockKeepingUnit != null) {
            stockKeepingUnit = stockKeepingUnit.strip().toUpperCase(Locale.ROOT);
        }
        if (reorderPoint == null) reorderPoint = 0L;
        if (defaultOrderQuantity == null) defaultOrderQuantity = 1L;
    }
}
