package com.freshloop.auth.controller;

import com.freshloop.auth.request.PasswordResetRequest;
import com.freshloop.auth.service.LoginAttemptService;
import com.freshloop.auth.service.PasswordResetService;
import com.freshloop.shared.error.ApiError;
import com.freshloop.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class PasswordResetController {
    private final PasswordResetService passwordResetService;
    private final LoginAttemptService attempts;

    public record RequestCode(@NotBlank @Email @Size(max = 254) String email) {}

    @PostMapping("/request-password-reset")
    public ResponseEntity<?> request(@Valid @RequestBody RequestCode body, HttpServletRequest request) {
        long retry = attempts.retryAfterSeconds(request.getRemoteAddr(), "password-reset");
        if (retry > 0) return ResponseEntity.status(429).header("Retry-After", Long.toString(retry))
                .body(ApiError.of("RATE_LIMITED", "Too many reset requests. Try again later.", List.of()));
        attempts.failed(request.getRemoteAddr(), "password-reset");
        passwordResetService.requestCode(body.email());
        return ResponseEntity.accepted().body(new ApiResponse<>(202,
                "If this email belongs to an active account, a reset code has been sent.", null));
    }

    @PostMapping("/reset-password")
    public ApiResponse<Void> reset(@Valid @RequestBody PasswordResetRequest body) {
        passwordResetService.resetPassword(body.email(), body.code(), body.password());
        return new ApiResponse<>(200, "Password reset. Sign in with your new password.", null);
    }
}
