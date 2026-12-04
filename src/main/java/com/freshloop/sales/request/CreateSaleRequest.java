package com.freshloop.sales.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

public record CreateSaleRequest(
        @NotNull(message = "Select a product.") UUID productId,
        @NotNull(message = "Quantity is required.")
        @Min(value = 1, message = "Quantity must be at least one.")
        @Max(value = 1000000, message = "Quantity must be at most 1,000,000.") Long quantity) {
}
