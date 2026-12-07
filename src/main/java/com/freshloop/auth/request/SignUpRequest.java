package com.freshloop.auth.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SignUpRequest(
        @NotBlank(message = "Store name is required.")
        @Size(max = 120, message = "Store name must be at most 120 characters.") String storeName,
        @NotBlank(message = "Username is required.")
        @Pattern(regexp = "[A-Za-z0-9._-]{3,40}", message = "Username must be 3 to 40 letters, digits, dots, underscores or hyphens.") String username,
        @NotBlank(message = "Email is required.")
        @Email(message = "Email must be valid.")
        @Size(max = 254, message = "Email must be at most 254 characters.") String email,
        @NotBlank(message = "Password is required.")
        @Size(min = 12, max = 128, message = "Password must be 12 to 128 characters.") String password) {
}
