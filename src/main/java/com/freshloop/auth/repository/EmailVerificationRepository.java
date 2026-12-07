package com.freshloop.auth.repository;

import com.freshloop.auth.entity.EmailVerification;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface EmailVerificationRepository extends Repository<EmailVerification, UUID> {
    EmailVerification save(EmailVerification verification);
    Optional<EmailVerification> findFirstByUserIdOrderByExpiresAtDesc(UUID userId);
}
