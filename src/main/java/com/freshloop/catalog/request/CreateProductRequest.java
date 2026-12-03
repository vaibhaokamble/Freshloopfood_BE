package com.freshloop.catalog.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Locale;

public record CreateProductRequest(
        @JsonProperty("sku") @NotBlank @Size(max = 40) String stockKeepingUnit,
        @NotBlank @Size(max = 120) String name,
        @NotBlank @Size(max = 30) String unit,
        @NotBlank @Pattern(regexp = "[0-9]{1,12}(?:\\.[0-9]{1,2})?")
        @DecimalMin("0.01") String sellingPrice) {

    public CreateProductRequest {
        if (stockKeepingUnit != null) {
            stockKeepingUnit = stockKeepingUnit.strip().toUpperCase(Locale.ROOT);
        }
    }
}
