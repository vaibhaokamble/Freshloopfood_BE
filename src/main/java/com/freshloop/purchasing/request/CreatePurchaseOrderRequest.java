package com.freshloop.purchasing.request;

import jakarta.validation.constraints.*;
import java.util.UUID;

public record CreatePurchaseOrderRequest(
        @NotBlank(message = "Order reference is required.")
        @Size(max = 80, message = "Order reference must be at most 80 characters.") String reference,
        @NotNull(message = "Select a product.") UUID productId,
        @NotNull(message = "Select a supplier.") UUID supplierId,
        @NotNull(message = "Ordered quantity is required.")
        @Min(value = 1, message = "Ordered quantity must be at least one.")
        @Max(value = 1000000, message = "Ordered quantity must be at most 1,000,000.") Long quantity) {}
