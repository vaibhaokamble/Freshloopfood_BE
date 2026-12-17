package com.freshloop.auth.service;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.EmailVerificationRepository;
import com.freshloop.auth.repository.AppUserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EmailVerificationServiceTest {
    private final EmailVerificationRepository verificationRepository = mock(EmailVerificationRepository.class);
    private final AppUserRepository appUserRepository = mock(AppUserRepository.class);
    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-06T12:00:00Z"), ZoneOffset.UTC);
    private final EmailVerificationService service = new EmailVerificationService(
            verificationRepository, appUserRepository, mailSender, passwordEncoder, clock, "FreshLoop");

    @Test
    void sendsSixDigitCodeAndStoresOnlyItsHash() {
        var user = user();
        when(verificationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.issueCode(user);

        var saved = org.mockito.ArgumentCaptor.forClass(com.freshloop.auth.entity.EmailVerification.class);
        verify(verificationRepository).save(saved.capture());
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        String delivered = java.util.regex.Pattern.compile("\\b[0-9]{6}\\b")
                .matcher(message.getValue().getText()).results().findFirst().orElseThrow().group();
        assertThat(saved.getValue().getCodeHash()).isNotEqualTo(delivered);
        assertThat(passwordEncoder.matches(delivered, saved.getValue().getCodeHash())).isTrue();
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(Instant.parse("2026-12-06T12:10:00Z"));
    }

    @Test
    void verifiesValidCodeAndActivatesUser() {
        var user = user();
        var verification = new com.freshloop.auth.entity.EmailVerification();
        verification.setUserId(user.getId());
        verification.setCodeHash(passwordEncoder.encode("123456"));
        verification.setExpiresAt(Instant.parse("2026-12-06T12:10:00Z"));
        when(verificationRepository.findFirstByUserIdOrderByExpiresAtDesc(user.getId())).thenReturn(Optional.of(verification));

        service.verify(user.getEmail(), "123456");

        assertThat(user.isActive()).isTrue();
        assertThat(verification.isUsed()).isTrue();
        verify(appUserRepository).save(user);
        verify(verificationRepository).save(verification);
    }

    @Test
    void rejectsExpiredCodeWithoutActivatingUser() {
        var user = user();
        var verification = new com.freshloop.auth.entity.EmailVerification();
        verification.setUserId(user.getId());
        verification.setCodeHash(passwordEncoder.encode("123456"));
        verification.setExpiresAt(Instant.parse("2026-12-06T11:59:59Z"));
        when(verificationRepository.findFirstByUserIdOrderByExpiresAtDesc(user.getId())).thenReturn(Optional.of(verification));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.verify(user.getEmail(), "123456"))
                .isInstanceOf(com.freshloop.shared.error.ApiException.class);

        assertThat(user.isActive()).isFalse();
        assertThat(verification.isUsed()).isFalse();
    }

    private AppUser user() {
        var user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setEmail("owner@example.com");
        user.setUsername("owner");
        user.setActive(false);
        when(appUserRepository.findLockedByEmail(user.getEmail())).thenReturn(Optional.of(user));
        return user;
    }

    @Test
    void missingSenderFailsBeforeSavingAnUndeliverableCode() {
        var unconfigured = new EmailVerificationService(verificationRepository, appUserRepository,
                mailSender, passwordEncoder, clock, "");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> unconfigured.issueCode(user()))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("MAIL_UNAVAILABLE"));
        org.mockito.Mockito.verifyNoInteractions(mailSender, verificationRepository);
    }

    private com.freshloop.auth.entity.EmailVerification codeFor(AppUser user) {
        var code = new com.freshloop.auth.entity.EmailVerification();
        code.setUserId(user.getId());
        code.setCodeHash(passwordEncoder.encode("123456"));
        code.setExpiresAt(clock.instant().plusSeconds(600));
        code.setSentAt(clock.instant().minusSeconds(61));
        code.setSendWindowStartedAt(clock.instant().minusSeconds(61));
        code.setSentInWindow(1);
        when(verificationRepository.findFirstByUserIdOrderByExpiresAtDesc(user.getId())).thenReturn(Optional.of(code));
        return code;
    }

    @Test
    void fifthWrongCodeLocksEvenTheCorrectCodeUntilResend() {
        var user = user();
        var code = codeFor(user);
        for (int i = 0; i < 5; i++) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.verify(user.getEmail(), "000000"))
                    .isInstanceOf(com.freshloop.shared.error.ApiException.class);
        }
        assertThat(code.getFailedAttempts()).isEqualTo(5);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.verify(user.getEmail(), "123456"))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("OTP_ATTEMPTS_EXCEEDED"));
        assertThat(user.isActive()).isFalse();
    }

    @Test
    void resendReplacesOldCodeAndResetsAttempts() {
        var user = user();
        var code = codeFor(user);
        code.setFailedAttempts(5);
        service.resend(" OWNER@example.com ");
        assertThat(passwordEncoder.matches("123456", code.getCodeHash())).isFalse();
        assertThat(code.getFailedAttempts()).isZero();
        assertThat(code.getSentInWindow()).isEqualTo(2);
        assertThat(code.getSentAt()).isEqualTo(clock.instant());
        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        String delivered = java.util.regex.Pattern.compile("\\b[0-9]{6}\\b")
                .matcher(message.getValue().getText()).results().findFirst().orElseThrow().group();
        assertThat(passwordEncoder.matches(delivered, code.getCodeHash())).isTrue();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.verify(user.getEmail(), "123456"))
                .isInstanceOf(com.freshloop.shared.error.ApiException.class);
        service.verify(user.getEmail(), delivered);
        assertThat(user.isActive()).isTrue();
    }

    @Test
    void resendCooldownAndHourlyLimitPreventSending() {
        var user = user();
        var code = codeFor(user);
        code.setSentAt(clock.instant().minusSeconds(59));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resend(user.getEmail()))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("OTP_COOLDOWN"));
        code.setSentAt(clock.instant().minusSeconds(60));
        code.setSentInWindow(10);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resend(user.getEmail()))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("OTP_SEND_LIMIT"));
        org.mockito.Mockito.verifyNoInteractions(mailSender);
        code.setSendWindowStartedAt(clock.instant().minusSeconds(3600));
        service.resend(user.getEmail());
        assertThat(code.getSentInWindow()).isEqualTo(1);
    }

    @Test
    void unknownVerifiedOrRevokedEmailExplainsThatVerificationIsNotPending() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resend("unknown@example.com"))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("VERIFICATION_NOT_PENDING"));
        var user = user();
        user.setActive(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resend(user.getEmail()))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("VERIFICATION_NOT_PENDING"));
        user.setActive(false);
        user.setAccessRevoked(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resend(user.getEmail()))
                .isInstanceOfSatisfying(com.freshloop.shared.error.ApiException.class,
                        error -> assertThat(error.getCode()).isEqualTo("VERIFICATION_NOT_PENDING"));
        org.mockito.Mockito.verifyNoInteractions(mailSender, verificationRepository);
    }

    @Test
    void usedCodeCannotBeReplayed() {
        var user = user();
        var code = codeFor(user);
        code.setUsed(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.verify(user.getEmail(), "123456"))
                .isInstanceOf(com.freshloop.shared.error.ApiException.class);
        assertThat(user.isActive()).isFalse();
    }
}
