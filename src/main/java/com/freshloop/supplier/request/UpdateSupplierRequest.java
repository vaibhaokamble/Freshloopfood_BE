package com.freshloop.supplier.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record UpdateSupplierRequest(
        @Size(max = 120, message = "Supplier name must be at most 120 characters.") String name,
        @Size(max = 120, message = "Contact name must be at most 120 characters.") String contactName,
        @Email(message = "Enter a valid supplier email address.")
        @Size(max = 254, message = "Email must be at most 254 characters.") String email,
        @Size(max = 30, message = "Phone must be at most 30 characters.") String phone,
        Boolean active,
        @NotNull(message = "Version is required.")
        @PositiveOrZero(message = "Version must be nonnegative.") Long version) {
}
