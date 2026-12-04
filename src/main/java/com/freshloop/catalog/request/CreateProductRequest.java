package com.freshloop.catalog.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record CreateProductRequest(
        @JsonProperty("sku") @NotBlank(message = "SKU is required.")
        @Size(max = 40, message = "SKU must be at most 40 characters.") String stockKeepingUnit,
        @NotBlank(message = "Product name is required.")
        @Size(max = 120, message = "Product name must be at most 120 characters.") String name,
        @NotBlank(message = "Unit is required.")
        @Size(max = 30, message = "Unit must be at most 30 characters.") String unit,
        @NotBlank(message = "Selling price is required.")
        @Pattern(regexp = "[0-9]{1,12}(?:\\.[0-9]{1,2})?",
                message = "Selling price must contain at most 12 whole digits and two decimal places.")
        @DecimalMin(value = "0.01", message = "Selling price must be at least 0.01.") String sellingPrice) {

    public CreateProductRequest {
        if (stockKeepingUnit != null) {
            stockKeepingUnit = stockKeepingUnit.strip().toUpperCase(Locale.ROOT);
        }
    }
}
