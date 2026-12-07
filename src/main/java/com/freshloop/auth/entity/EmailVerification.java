package com.freshloop.auth.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "email_verification")
@Getter
@Setter
@NoArgsConstructor
public class EmailVerification {
    @Id
    private UUID id = UUID.randomUUID();
    private UUID userId;
    private String codeHash;
    private Instant expiresAt;
    private boolean used;
    private Instant sentAt;
    private int failedAttempts;
    private Instant sendWindowStartedAt;
    private int sentInWindow;
}
