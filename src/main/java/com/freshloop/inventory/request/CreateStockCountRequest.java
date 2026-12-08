package com.freshloop.inventory.request;

import jakarta.validation.constraints.*;

public record CreateStockCountRequest(
        @NotNull(message = "Enter the quantity physically counted.")
        @Min(value = 0, message = "Count cannot be negative.")
        @Max(value = 1000000, message = "Count must be at most 1,000,000.") Long countedQuantity,
        @NotBlank(message = "A stock-count reason is required.")
        @Size(max = 500, message = "Reason must be at most 500 characters.") String reason,
        @NotNull(message = "Reload the batch before counting.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {}
