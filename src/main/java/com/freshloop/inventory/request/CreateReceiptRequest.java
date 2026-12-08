package com.freshloop.inventory.request;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

public record CreateReceiptRequest(
        @NotNull(message = "Select a product.") UUID productId,
        @NotNull(message = "Select a supplier.") UUID supplierId,
        @NotBlank(message = "Batch code is required.")
        @Size(max = 80, message = "Batch code must be at most 80 characters.") String batchCode,
        @NotNull(message = "Quantity is required.")
        @Min(value = 1, message = "Quantity must be at least one.")
        @Max(value = 1000000, message = "Quantity must be at most 1,000,000.") Long quantity,
        @NotBlank(message = "Unit cost is required.")
        @Pattern(regexp = "[0-9]{1,12}(?:\\.[0-9]{1,2})?",
                message = "Unit cost must have at most 12 whole digits and two decimal places.")
        @DecimalMin(value = "0.00", message = "Unit cost cannot be negative.") String unitCost,
        @NotNull(message = "Received date is required.") LocalDate receivedOn,
        @NotNull(message = "Expiry date is required.") LocalDate expiresOn,
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID purchaseOrderId) {
    public CreateReceiptRequest(UUID productId, UUID supplierId, String batchCode, Long quantity,
            String unitCost, LocalDate receivedOn, LocalDate expiresOn) {
        this(productId, supplierId, batchCode, quantity, unitCost, receivedOn, expiresOn, null);
    }
}
