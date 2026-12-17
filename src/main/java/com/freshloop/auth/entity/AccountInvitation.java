package com.freshloop.auth.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class AccountInvitation {
    @Id private UUID id;
    private UUID storeId;
    private String email;
    private String role;
    private UUID supplierId;
    private String tokenHash;
    private Instant expiresAt;
    private boolean used;
    private UUID createdBy;
    private Instant createdAt;
}
