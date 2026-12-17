package com.freshloop.auth.service;

import com.freshloop.auth.entity.PasswordReset;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.repository.PasswordResetRepository;
import com.freshloop.shared.error.ApiException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {
    private final AppUserRepository users;
    private final PasswordResetRepository resets;
    private final JavaMailSender mail;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final String from;
    private final SecureRandom random = new SecureRandom();

    public PasswordResetService(AppUserRepository users, PasswordResetRepository resets,
            JavaMailSender mail, PasswordEncoder encoder, Clock clock,
            @Value("${freshloop.mail.from:}") String from) {
        this.users = users;
        this.resets = resets;
        this.mail = mail;
        this.encoder = encoder;
        this.clock = clock;
        this.from = from;
    }

    @Transactional
    public void requestCode(String email) {
        var user = users.findLockedByEmail(email.strip().toLowerCase(Locale.ROOT));
        if (user.isEmpty() || !user.get().isActive() || user.get().isAccessRevoked())
            throw new ApiException(HttpStatus.CONFLICT, "PASSWORD_RESET_UNAVAILABLE",
                    "Password reset is unavailable for this email. Create an account if you have not registered, or verify your signup email first. If access was removed, contact the store owner.");
        if (from.isBlank()) throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                "MAIL_UNAVAILABLE", "Email delivery is unavailable. Try again later.");
        var reset = resets.findByUserId(user.get().getId()).orElseGet(PasswordReset::new);
        var now = clock.instant();
        if (reset.getSentAt() != null && now.isBefore(reset.getSentAt().plusSeconds(60)))
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RESET_COOLDOWN", "Wait 60 seconds between reset emails.");
        if (reset.getSendWindowStartedAt() != null && now.isBefore(reset.getSendWindowStartedAt().plusSeconds(3600))
                && reset.getSentInWindow() >= 10)
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RESET_SEND_LIMIT", "Reset email limit reached. Try again in one hour.");
        String code;
        do { code = "%06d".formatted(random.nextInt(1_000_000)); }
        while (reset.getCodeHash() != null && encoder.matches(code, reset.getCodeHash()));
        reset.setUserId(user.get().getId());
        reset.setCodeHash(encoder.encode(code));
        reset.setExpiresAt(now.plusSeconds(600));
        reset.setSentAt(now);
        reset.setFailedAttempts(0);
        reset.setUsed(false);
        if (reset.getSendWindowStartedAt() == null || !now.isBefore(reset.getSendWindowStartedAt().plusSeconds(3600))) {
            reset.setSendWindowStartedAt(now);
            reset.setSentInWindow(0);
        }
        reset.setSentInWindow(reset.getSentInWindow() + 1);
        resets.save(reset);
        var message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(user.get().getEmail());
        message.setSubject("FreshLoop password reset code");
        message.setText("Your FreshLoop password reset code is " + code
                + ". It expires in 10 minutes. If you did not request this, you can ignore this email.");
        mail.send(message);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void resetPassword(String email, String code, String password) {
        var user = users.findLockedByEmail(email.strip().toLowerCase(Locale.ROOT))
                .filter(candidate -> candidate.isActive() && !candidate.isAccessRevoked()).orElseThrow(this::invalidCode);
        var reset = resets.findByUserId(user.getId())
                .filter(candidate -> !candidate.isUsed() && candidate.getExpiresAt().isAfter(clock.instant()))
                .orElseThrow(this::invalidCode);
        if (reset.getFailedAttempts() >= 5) throw locked();
        if (!encoder.matches(code, reset.getCodeHash())) {
            reset.setFailedAttempts(reset.getFailedAttempts() + 1);
            resets.save(reset);
            if (reset.getFailedAttempts() >= 5) throw locked();
            throw invalidCode();
        }
        user.setPasswordHash(encoder.encode(password));
        user.setSessionVersion(Math.addExact(user.getSessionVersion(), 1));
        users.save(user);
        reset.setUsed(true);
        resets.save(reset);
    }

    private ApiException invalidCode() {
        return new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_RESET_INVALID",
                "The reset code is invalid or expired. Check it or request a new code.");
    }
    private ApiException locked() {
        return new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RESET_ATTEMPTS_EXCEEDED",
                "Too many incorrect codes. Request a new reset code.");
    }
}
