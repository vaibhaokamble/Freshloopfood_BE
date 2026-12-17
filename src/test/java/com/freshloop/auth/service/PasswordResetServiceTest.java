package com.freshloop.auth.service;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.entity.PasswordReset;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.repository.PasswordResetRepository;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {
    final AppUserRepository users = mock(AppUserRepository.class);
    final PasswordResetRepository resets = mock(PasswordResetRepository.class);
    final JavaMailSender mail = mock(JavaMailSender.class);
    final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    final Clock clock = Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC);
    final PasswordResetService service = new PasswordResetService(users, resets, mail, encoder, clock, "sender@example.com");

    AppUser user() {
        var user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setEmail("owner@example.com");
        user.setUsername("owner");
        user.setPasswordHash(encoder.encode("old-password-123"));
        user.setActive(true);
        when(users.findLockedByEmail(user.getEmail())).thenReturn(Optional.of(user));
        return user;
    }

    PasswordReset code(AppUser user) {
        var reset = new PasswordReset();
        reset.setUserId(user.getId());
        reset.setCodeHash(encoder.encode("012345"));
        reset.setExpiresAt(clock.instant().plusSeconds(600));
        reset.setSentAt(clock.instant().minusSeconds(61));
        reset.setSendWindowStartedAt(clock.instant().minusSeconds(61));
        reset.setSentInWindow(1);
        when(resets.findByUserId(user.getId())).thenReturn(Optional.of(reset));
        return reset;
    }

    @Test void validCodeChangesPasswordRevokesSessionsAndRejectsReplay() {
        var user = user();
        var reset = code(user);
        service.resetPassword(user.getEmail(), "012345", "new-password-123");
        assertThat(encoder.matches("new-password-123", user.getPasswordHash())).isTrue();
        assertThat(encoder.matches("old-password-123", user.getPasswordHash())).isFalse();
        assertThat(user.getSessionVersion()).isEqualTo(1);
        assertThat(reset.isUsed()).isTrue();
        verify(users).save(user);
        assertThatThrownBy(() -> service.resetPassword(user.getEmail(), "012345", "another-password"))
                .isInstanceOf(ApiException.class);
        assertThat(user.getSessionVersion()).isEqualTo(1);
        when(users.findByUsername("owner")).thenReturn(Optional.of(user));
        var provider = new org.springframework.security.authentication.dao.DaoAuthenticationProvider(new AppUserDetailsService(users));
        provider.setPasswordEncoder(encoder);
        assertThat(provider.authenticate(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "owner", "new-password-123")).isAuthenticated()).isTrue();
        assertThatThrownBy(() -> provider.authenticate(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "owner", "old-password-123"))).isInstanceOf(org.springframework.security.authentication.BadCredentialsException.class);
    }

    @Test void fiveWrongAttemptsLockCorrectCodeWithoutChangingPassword() {
        var user = user();
        var original = user.getPasswordHash();
        var reset = code(user);
        for (int i = 0; i < 5; i++) assertThatThrownBy(() -> service.resetPassword(user.getEmail(), "999999", "new-password-123"))
                .isInstanceOf(ApiException.class);
        assertThat(reset.getFailedAttempts()).isEqualTo(5);
        assertThatThrownBy(() -> service.resetPassword(user.getEmail(), "012345", "new-password-123"))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getCode()).isEqualTo("RESET_ATTEMPTS_EXCEEDED"));
        assertThat(user.getPasswordHash()).isEqualTo(original);
        verify(users, never()).save(any());
    }

    @Test void expiredCodeCannotChangePassword() {
        var user = user();
        code(user).setExpiresAt(clock.instant());
        assertThatThrownBy(() -> service.resetPassword(user.getEmail(), "012345", "new-password-123"))
                .isInstanceOf(ApiException.class);
        verify(users, never()).save(any());
    }

    @Test void requestReplacesOldCodeAndDeliversOnlyPlaintextEmail() {
        var user = user();
        var reset = code(user);
        reset.setFailedAttempts(5);
        service.requestCode(" OWNER@example.com ");
        assertThat(encoder.matches("012345", reset.getCodeHash())).isFalse();
        assertThat(reset.getFailedAttempts()).isZero();
        assertThat(reset.getSentInWindow()).isEqualTo(2);
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        var delivered = java.util.regex.Pattern.compile("\\b[0-9]{6}\\b").matcher(message.getValue().getText())
                .results().findFirst().orElseThrow().group();
        assertThat(encoder.matches(delivered, reset.getCodeHash())).isTrue();
        assertThat(reset.getCodeHash()).isNotEqualTo(delivered);
    }

    @Test void cooldownHourlyLimitAndWindowReset() {
        var user = user();
        var reset = code(user);
        reset.setSentAt(clock.instant().minusSeconds(59));
        assertThatThrownBy(() -> service.requestCode(user.getEmail())).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getCode()).isEqualTo("RESET_COOLDOWN"));
        reset.setSentAt(clock.instant().minusSeconds(60));
        reset.setSentInWindow(10);
        assertThatThrownBy(() -> service.requestCode(user.getEmail())).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getCode()).isEqualTo("RESET_SEND_LIMIT"));
        verifyNoInteractions(mail);
        reset.setSendWindowStartedAt(clock.instant().minusSeconds(3600));
        service.requestCode(user.getEmail());
        assertThat(reset.getSentInWindow()).isEqualTo(1);
    }

    @Test void unknownInactiveAndRevokedAccountsReturnAnActionableErrorWithoutSendingMail() {
        assertThatThrownBy(() -> service.requestCode("unknown@example.com"))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("PASSWORD_RESET_UNAVAILABLE"));
        var user = user();
        user.setActive(false);
        assertThatThrownBy(() -> service.requestCode(user.getEmail()))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("PASSWORD_RESET_UNAVAILABLE"));
        user.setActive(true);
        user.setAccessRevoked(true);
        assertThatThrownBy(() -> service.requestCode(user.getEmail()))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("PASSWORD_RESET_UNAVAILABLE"));
        verifyNoInteractions(mail, resets);
    }

    @Test void missingMailConfigurationFailsBeforeStoringCode() {
        var user = user();
        var unconfigured = new PasswordResetService(users, resets, mail, encoder, clock, "");
        assertThatThrownBy(() -> unconfigured.requestCode(user.getEmail())).isInstanceOf(ApiException.class);
        verifyNoInteractions(resets, mail);
    }
}
