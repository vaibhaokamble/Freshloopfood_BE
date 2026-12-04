package com.freshloop.catalog.request;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateProductRequest(
        @Size(max = 120, message = "Product name must be at most 120 characters.") String name,
        @Size(max = 30, message = "Unit must be at most 30 characters.") String unit,
        @Pattern(regexp = "[0-9]{1,12}(?:\\.[0-9]{1,2})?",
                message = "Selling price must have at most 12 whole digits and two decimal places.")
        @DecimalMin(value = "0.01", message = "Selling price must be at least 0.01.") String sellingPrice,
        Boolean active,
        @NotNull(message = "Version is required.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {
}
