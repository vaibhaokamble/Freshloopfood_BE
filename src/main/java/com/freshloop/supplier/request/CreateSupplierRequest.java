package com.freshloop.supplier.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateSupplierRequest(
        @NotBlank(message = "Supplier name is required.")
        @Size(max = 120, message = "Supplier name must be at most 120 characters.") String name,
        @Size(max = 120, message = "Contact name must be at most 120 characters.") String contactName,
        @Email(message = "Enter a valid supplier email address.")
        @Size(max = 254, message = "Email must be at most 254 characters.") String email,
        @Size(max = 30, message = "Phone must be at most 30 characters.") String phone) {
}
