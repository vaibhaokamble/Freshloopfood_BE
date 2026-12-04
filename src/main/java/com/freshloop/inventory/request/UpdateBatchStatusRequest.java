package com.freshloop.inventory.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateBatchStatusRequest(
        @NotBlank(message = "Choose a batch status.")
        @Pattern(regexp = "ACTIVE|BLOCKED", message = "Status must be ACTIVE or BLOCKED.") String status,
        @NotBlank(message = "A review reason is required.")
        @Size(max = 500, message = "Reason must be at most 500 characters.") String reason,
        @NotNull(message = "Version is required.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {
}
