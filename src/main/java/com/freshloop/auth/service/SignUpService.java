package com.freshloop.auth.service;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.request.SignUpRequest;
import com.freshloop.settings.entity.Store;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.error.ApiError;
import java.time.Clock;
import java.util.Locale;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SignUpService {
    private final StoreRepository storeRepository;
    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final EmailVerificationService emailVerificationService;

    @Transactional
    public AuthenticatedUser signUp(SignUpRequest signUpRequest) {
        var username = signUpRequest.username().toLowerCase(Locale.ROOT);
        var email = signUpRequest.email().strip().toLowerCase(Locale.ROOT);
        if (appUserRepository.existsByUsername(username)) throw usernameTaken();
        if (appUserRepository.existsByEmail(email)) throw emailTaken();
        var store = new Store();
        store.setName(signUpRequest.storeName().strip());
        store.setTimezone("Asia/Kolkata");
        store.setCurrency("INR");
        store.setNearExpiryDays(3);
        store.setCreatedAt(clock.instant());
        storeRepository.saveAndFlush(store);

        var scheduledActor = new AppUser();
        scheduledActor.setId(UUID.randomUUID());
        scheduledActor.setStoreId(store.getId());
        scheduledActor.setUsername("local-development-" + store.getId());
        scheduledActor.setPasswordHash("!disabled!");
        scheduledActor.setRole("ADMIN");
        scheduledActor.setActive(false);
        appUserRepository.saveAndFlush(scheduledActor);

        var user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setStoreId(store.getId());
        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(signUpRequest.password()));
        user.setRole("ADMIN");
        user.setActive(false);
        try {
            appUserRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation) {
                    if ("app_user_username_key".equals(violation.getConstraintName())) throw usernameTaken();
                    if ("app_user_email_unique_idx".equals(violation.getConstraintName())) throw emailTaken();
                }
            }
            throw exception;
        }
        emailVerificationService.issueCode(user);
        return new AuthenticatedUser(user.getId(), store.getId(), username, user.getPasswordHash(), "ADMIN", false);
    }

    private ApiException usernameTaken() {
        return new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "This username is already registered.",
                List.of(new ApiError.FieldError("username", "Choose another username.")));
    }

    private ApiException emailTaken() {
        return new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email is already registered.",
                List.of(new ApiError.FieldError("email", "Use another email address or sign in.")));
    }
}
