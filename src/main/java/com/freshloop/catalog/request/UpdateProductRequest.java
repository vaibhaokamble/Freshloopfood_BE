package com.freshloop.catalog.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record UpdateProductRequest(
        @Size(max = 120, message = "Product name must be at most 120 characters.") String name,
        @Pattern(regexp = "(?s).*\\p{L}.*", message = "Enter a unit of measure such as packet, bottle or kg, not a stock quantity.")
        @Size(max = 30, message = "Unit must be at most 30 characters.") String unit,
        @Pattern(regexp = "[0-9]{1,12}(?:\\.[0-9]{1,2})?",
                message = "Selling price must have at most 12 whole digits and two decimal places.")
        @DecimalMin(value = "0.01", message = "Selling price must be at least 0.01.") String sellingPrice,
        Boolean active,
        @Min(value = 0, message = "Reorder point cannot be negative.")
        @Max(value = 1000000, message = "Reorder point must be at most 1,000,000.") Long reorderPoint,
        UUID preferredSupplierId,
        @Min(value = 1, message = "Default order quantity must be at least 1.")
        @Max(value = 1000000, message = "Default order quantity must be at most 1,000,000.") Long defaultOrderQuantity,
        @NotNull(message = "Version is required.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {
    public UpdateProductRequest(String name, String unit, String sellingPrice, Boolean active, Long version) {
        this(name, unit, sellingPrice, active, null, null, null, version);
    }

    public UpdateProductRequest(String name, String unit, String sellingPrice, Boolean active,
            Long reorderPoint, Long version) {
        this(name, unit, sellingPrice, active, reorderPoint, null, null, version);
    }
}
