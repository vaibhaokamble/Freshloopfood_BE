package com.freshloop.alert.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ReviewAlertRequest(
        @NotBlank(message = "Choose a review status.")
        @Pattern(regexp = "ACKNOWLEDGED|RESOLVED", message = "Status must be ACKNOWLEDGED or RESOLVED.") String status,
        @Size(max = 500, message = "Note must be at most 500 characters.") String note,
        @NotNull(message = "Version is required.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {
}
