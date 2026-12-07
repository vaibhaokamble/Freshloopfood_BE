package com.freshloop.auth.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class PasswordReset {
    @Id private UUID id = UUID.randomUUID();
    private UUID userId;
    private String codeHash;
    private Instant expiresAt;
    private Instant sentAt;
    private int failedAttempts;
    private Instant sendWindowStartedAt;
    private int sentInWindow;
    private boolean used;
}
