package com.freshloop.auth.service;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.entity.EmailVerification;
import com.freshloop.auth.repository.EmailVerificationRepository;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.security.SecureRandom;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EmailVerificationService {
    private final EmailVerificationRepository verificationRepository;
    private final AppUserRepository appUserRepository;
    private final JavaMailSender mailSender;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public EmailVerificationService(EmailVerificationRepository verificationRepository,
            AppUserRepository appUserRepository, JavaMailSender mailSender,
            PasswordEncoder passwordEncoder, Clock clock,
            @Value("${freshloop.mail.from:}") String from) {
        this.verificationRepository = verificationRepository;
        this.appUserRepository = appUserRepository;
        this.mailSender = mailSender;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
        this.from = from;
    }

    @Transactional
    public void issueCode(AppUser user) {
        sendCode(user, new EmailVerification());
    }

    @Transactional
    public void resend(String email) {
        var user = appUserRepository.findLockedByEmail(email.strip().toLowerCase(Locale.ROOT));
        if (user.isEmpty() || user.get().isActive() || user.get().isAccessRevoked())
            throw new ApiException(HttpStatus.CONFLICT, "VERIFICATION_NOT_PENDING",
                    "No email verification is pending for this address. Sign in if you already verified it, or create your account first.");
        var verification = verificationRepository.findFirstByUserIdOrderByExpiresAtDesc(user.get().getId())
                .orElseGet(EmailVerification::new);
        if (verification.getSentAt() != null
                && clock.instant().isBefore(verification.getSentAt().plusSeconds(60))) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_COOLDOWN",
                    "Wait 60 seconds between verification emails.");
        }
        if (verification.getSendWindowStartedAt() != null
                && clock.instant().isBefore(verification.getSendWindowStartedAt().plusSeconds(3600))
                && verification.getSentInWindow() >= 10) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_SEND_LIMIT",
                    "Verification email limit reached. Try again in one hour.");
        }
        sendCode(user.get(), verification);
    }

    private void sendCode(AppUser user, EmailVerification verification) {
        if (from.isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "MAIL_UNAVAILABLE", "Email delivery is unavailable. Try again later.");
        String code;
        do {
            code = "%06d".formatted(random.nextInt(1_000_000));
//        } while (verification.getCodeHash() != null
//                && passwordEncoder.matches(code, verification.getCodeHash()));
        }
            while (verification.getCodeHash() != null
                    && code.equals(verification.getCodeHash()));;
        verification.setUserId(user.getId());
//        verification.setCodeHash(passwordEncoder.encode(code));
        verification.setCodeHash(code);
        verification.setExpiresAt(clock.instant().plus(Duration.ofMinutes(10)));
        verification.setSentAt(clock.instant());
        verification.setFailedAttempts(0);
        verification.setUsed(false);
        if (verification.getSendWindowStartedAt() == null
                || !clock.instant().isBefore(verification.getSendWindowStartedAt().plusSeconds(3600))) {
            verification.setSendWindowStartedAt(clock.instant());
            verification.setSentInWindow(0);
        }
        verification.setSentInWindow(verification.getSentInWindow() + 1);
        verificationRepository.save(verification);

        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.getEmail());
        message.setSubject("FreshLoop email verification code");
        message.setText("Your FreshLoop verification code is " + code + ". It expires in 10 minutes.");
        mailSender.send(message);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void verify(String email, String code) {
        var user = appUserRepository.findLockedByEmail(email.strip().toLowerCase(Locale.ROOT))
                .filter(candidate -> !candidate.isActive() && !candidate.isAccessRevoked()).orElseThrow(this::invalidCode);
        var verification = verificationRepository.findFirstByUserIdOrderByExpiresAtDesc(user.getId())
                .filter(candidate -> !candidate.isUsed() && candidate.getExpiresAt().isAfter(clock.instant()))
                .orElseThrow(this::invalidCode);
        if (verification.getFailedAttempts() >= 5) throw attemptsExceeded();
//        if (!passwordEncoder.matches(code, verification.getCodeHash())) {
        if (!code.equals(verification.getCodeHash())) {
            verification.setFailedAttempts(verification.getFailedAttempts() + 1);
            verificationRepository.save(verification);
            if (verification.getFailedAttempts() >= 5) throw attemptsExceeded();
            throw invalidCode();
        }
        user.setActive(true);
        appUserRepository.save(user);
        verification.setUsed(true);
        verificationRepository.save(verification);
    }

    private ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "EMAIL_VERIFICATION_INVALID",
                "The verification code is invalid or expired. Check it or request a new code.");
    }

    private ApiException attemptsExceeded() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "OTP_ATTEMPTS_EXCEEDED",
                "Too many incorrect codes. Request a new verification code.");
    }
}
