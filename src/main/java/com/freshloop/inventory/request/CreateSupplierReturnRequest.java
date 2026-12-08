package com.freshloop.inventory.request;

import jakarta.validation.constraints.*;

public record CreateSupplierReturnRequest(
        @NotNull(message = "Enter the quantity sent back.")
        @Min(value = 1, message = "Return quantity must be at least 1.")
        @Max(value = 1000000, message = "Return quantity must be at most 1,000,000.") Long quantity,
        @NotBlank(message = "A return reason is required.")
        @Size(max = 500, message = "Reason must be at most 500 characters.") String reason,
        @NotNull(message = "Reload the batch before returning stock.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {}
