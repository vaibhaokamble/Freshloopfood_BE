package com.freshloop.auth.repository;

import com.freshloop.auth.entity.PasswordReset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface PasswordResetRepository extends Repository<PasswordReset, UUID> {
    Optional<PasswordReset> findByUserId(UUID userId);
    PasswordReset save(PasswordReset reset);
}
