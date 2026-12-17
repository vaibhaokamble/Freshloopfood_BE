package com.freshloop.auth.controller;

import com.freshloop.auth.service.AuthenticatedUser;
import com.freshloop.auth.service.LoginAttemptService;
import com.freshloop.auth.service.SignUpService;
import com.freshloop.auth.service.EmailVerificationService;
import com.freshloop.auth.request.SignUpRequest;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.error.ApiError;
import com.freshloop.shared.response.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthenticationController {
    private final AuthenticationManager authenticationManager;
    private final HttpSessionSecurityContextRepository securityContextRepository;
    private final StoreRepository storeRepository;
    private final LoginAttemptService loginAttemptService;
    private final SignUpService signUpService;
    private final EmailVerificationService emailVerificationService;

    public record StoreIdentity(UUID id, String name) {}
    public record CurrentUser(UUID id, String username, String role, StoreIdentity store) {}
    public record CsrfDetails(String headerName, String token) {}
    public record EmailVerificationRequest(
            @NotBlank @Email String email,
            @NotBlank @Pattern(regexp = "\\d{6}") String code) {}
    public record ResendVerificationRequest(@NotBlank @Email
            @jakarta.validation.constraints.Size(max = 254) String email) {}

    @GetMapping("/csrf")
    public CsrfDetails csrf(CsrfToken csrfToken) {
        return new CsrfDetails(csrfToken.getHeaderName(), csrfToken.getToken());
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestParam String username, @RequestParam String password,
            @RequestParam(defaultValue = "") String access,
            HttpServletRequest request, HttpServletResponse response) {
        long retryAfter = loginAttemptService.retryAfterSeconds(request.getRemoteAddr(), username);
        if (retryAfter > 0) return ResponseEntity.status(429).header("Retry-After", Long.toString(retryAfter))
                .body(ApiError.of("RATE_LIMITED", "Too many sign-in attempts. Try again later.", List.of()));
        try {
            var authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(username, password));
            var principal = (AuthenticatedUser) authentication.getPrincipal();
            if (!access.isBlank() && !access.equals(principal.role()))
                throw new org.springframework.security.authentication.BadCredentialsException("Account type mismatch");
            establishSession(authentication, request, response);
            loginAttemptService.succeeded(request.getRemoteAddr(), username);
            return ResponseEntity.ok(new ApiResponse<>(200, "Signed in successfully.", currentUser(authentication)));
        } catch (AuthenticationException exception) {
            loginAttemptService.failed(request.getRemoteAddr(), username);
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
                    ApiError.of("AUTHENTICATION_FAILED", "Check your account type, username and password.", List.of()));
        }
    }

    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<Void>> signUp(@Valid @RequestBody SignUpRequest signUpRequest) {
        signUpService.signUp(signUpRequest);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new ApiResponse<>(202,
                "Verification code sent to your email.", null));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<ApiResponse<Void>> verifyEmail(@Valid @RequestBody EmailVerificationRequest request) {
        emailVerificationService.verify(request.email(), request.code());
        return ResponseEntity.ok(new ApiResponse<>(200, "Email verified. You can now sign in.", null));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@Valid @RequestBody ResendVerificationRequest request,
            HttpServletRequest httpRequest) {
        String key = "otp-resend:" + request.email();
        long retryAfter = loginAttemptService.retryAfterSeconds(httpRequest.getRemoteAddr(), key);
        if (retryAfter > 0)
            return ResponseEntity.status(429).header("Retry-After", Long.toString(retryAfter))
                    .body(ApiError.of("RATE_LIMITED", "Too many requests. Try again later.", List.of()));
        loginAttemptService.failed(httpRequest.getRemoteAddr(), key);
        emailVerificationService.resend(request.email());
        return ResponseEntity.accepted().body(new ApiResponse<>(202,
                "A new verification code was sent to your signup email.", null));
    }

    private void establishSession(Authentication authentication, HttpServletRequest request,
            HttpServletResponse response) {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        if (request.getSession(false) != null) request.changeSessionId();
        securityContextRepository.saveContext(context, request, response);
    }

    @GetMapping("/me")
    public ApiResponse<CurrentUser> me(Authentication authentication) {
        return new ApiResponse<>(200, "Current user retrieved successfully.", currentUser(authentication));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
        return ResponseEntity.noContent().build();
    }

    private CurrentUser currentUser(Authentication authentication) {
        var user = (AuthenticatedUser) authentication.getPrincipal();
        var store = storeRepository.findStoreReferenceById(user.storeId()).orElseThrow();
        return new CurrentUser(user.id(), user.username(), user.role(), new StoreIdentity(store.getId(), store.getName()));
    }
}
