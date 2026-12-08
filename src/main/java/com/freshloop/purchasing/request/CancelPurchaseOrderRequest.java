package com.freshloop.purchasing.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record CancelPurchaseOrderRequest(
        @NotBlank(message = "Cancellation reason is required.")
        @Size(max = 500, message = "Cancellation reason must be at most 500 characters.") String reason,
        @NotNull(message = "Version is required.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {}
