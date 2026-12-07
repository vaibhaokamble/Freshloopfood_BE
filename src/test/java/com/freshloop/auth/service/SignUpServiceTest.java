package com.freshloop.auth.service;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.request.SignUpRequest;
import com.freshloop.settings.entity.Store;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SignUpServiceTest {
    private final StoreRepository storeRepository = mock(StoreRepository.class);
    private final AppUserRepository appUserRepository = mock(AppUserRepository.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC);
    private final EmailVerificationService emailVerificationService = mock(EmailVerificationService.class);
    private final SignUpService signUpService = new SignUpService(
            storeRepository, appUserRepository, passwordEncoder, clock, emailVerificationService);

    @Test
    void createsStoreDisabledScheduledActorAndAdminWithHashedPassword() {
        var storeId = UUID.randomUUID();
        when(storeRepository.saveAndFlush(any(Store.class))).thenAnswer(invocation -> {
            Store store = invocation.getArgument(0);
            store.setId(storeId);
            return store;
        });
        var savedUsers = new java.util.ArrayList<AppUser>();
        when(appUserRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            savedUsers.add(user);
            return user;
        });

        var owner = signUpService.signUp(new SignUpRequest("  Corner Foods  ", "Owner", "owner@example.com", "a-strong-password"));

        assertThat(owner.storeId()).isEqualTo(storeId);
        assertThat(owner.username()).isEqualTo("owner");
        assertThat(owner.role()).isEqualTo("ADMIN");
        assertThat(passwordEncoder.matches("a-strong-password", owner.getPassword())).isTrue();
        assertThat(savedUsers).hasSize(2);
        assertThat(savedUsers.get(0).getUsername()).isEqualTo("local-development-" + storeId);
        assertThat(savedUsers.get(0).isActive()).isFalse();
        assertThat(savedUsers.get(1).getId()).isEqualTo(owner.id());
        assertThat(savedUsers.get(1).isActive()).isFalse();
        verify(emailVerificationService).issueCode(savedUsers.get(1));
        verify(storeRepository).saveAndFlush(any(Store.class));
    }

    @Test
    void duplicateUsernameDoesNotCreateStore() {
        when(appUserRepository.existsByUsername("owner")).thenReturn(true);

        assertThatThrownBy(() -> signUpService.signUp(
                new SignUpRequest("Corner Foods", "Owner", "owner@example.com", "a-strong-password")))
                .isInstanceOfSatisfying(ApiException.class, error ->
                        assertThat(error.getCode()).isEqualTo("USERNAME_TAKEN"));
        org.mockito.Mockito.verifyNoInteractions(storeRepository);
    }

    @Test
    void duplicateEmailDoesNotCreateStoreAndIdentifiesEmailField() {
        when(appUserRepository.existsByEmail("owner@example.com")).thenReturn(true);

        assertThatThrownBy(() -> signUpService.signUp(
                new SignUpRequest("Corner Foods", "different-owner", "owner@example.com", "a-strong-password")))
                .isInstanceOfSatisfying(ApiException.class, error -> {
                    assertThat(error.getCode()).isEqualTo("EMAIL_TAKEN");
                    assertThat(error.getFieldErrors()).extracting("field").containsExactly("email");
                });
        org.mockito.Mockito.verifyNoInteractions(storeRepository);
    }

    @Test
    void concurrentDuplicateEmailUsesConstraintWithoutQueryingAbortedTransaction() {
        when(storeRepository.saveAndFlush(any(Store.class))).thenAnswer(invocation -> {
            Store store = invocation.getArgument(0);
            store.setId(UUID.randomUUID());
            return store;
        });
        when(appUserRepository.saveAndFlush(any(AppUser.class))).thenAnswer(invocation -> {
            AppUser user = invocation.getArgument(0);
            if (user.getEmail() != null) {
                throw new org.springframework.dao.DataIntegrityViolationException("duplicate",
                        new org.hibernate.exception.ConstraintViolationException("duplicate",
                                new java.sql.SQLException("duplicate", "23505"), "app_user_email_unique_idx"));
            }
            return user;
        });

        assertThatThrownBy(() -> signUpService.signUp(new SignUpRequest(
                "Corner Foods", "owner", "owner@example.com", "a-strong-password")))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("EMAIL_TAKEN"));
        verify(appUserRepository, org.mockito.Mockito.times(1)).existsByEmail("owner@example.com");
        verify(appUserRepository, org.mockito.Mockito.times(1)).existsByUsername("owner");
    }
}
