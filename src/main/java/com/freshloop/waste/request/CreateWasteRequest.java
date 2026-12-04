package com.freshloop.waste.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateWasteRequest(
        @NotNull(message = "Select a batch.") UUID batchId,
        @NotNull(message = "Quantity is required.")
        @Min(value = 1, message = "Quantity must be at least one.")
        @Max(value = 1000000, message = "Quantity must be at most 1,000,000.") Long quantity,
        @NotNull(message = "Choose a waste reason.")
        @Pattern(regexp = "EXPIRED|DAMAGED|SPOILED|OTHER", message = "Choose a valid waste reason.") String reason,
        @Size(max = 500, message = "Note must be at most 500 characters.")
        @Pattern(regexp = "[^\\x00]*", message = "Note must use valid text characters.") String note) {
}
