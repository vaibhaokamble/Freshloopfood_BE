package com.freshloop.auth.request;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public record PasswordResetRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Pattern(regexp = "[0-9]{6}", message = "Enter the six-digit reset code.") String code,
        @NotBlank @Size(min = 12, max = 72, message = "Password must be 12 to 72 characters.") String password,
        @NotBlank @Size(max = 72) String confirmation) {
    @AssertTrue(message = "Passwords do not match.")
    public boolean isPasswordsMatch() { return Objects.equals(password, confirmation); }

    @AssertTrue(message = "Password must be at most 72 UTF-8 bytes.")
    public boolean isPasswordWithinByteLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }
}
