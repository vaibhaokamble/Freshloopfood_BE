package com.freshloop.auth.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "app_user")
@Getter
@Setter
@NoArgsConstructor
public class AppUser {
    @Id
    private UUID id;
    private UUID storeId;
    private String username;
    private String email;
    private String passwordHash;
    private String role;
    private boolean active;
    private long sessionVersion;
    private UUID supplierId;
    private boolean accessRevoked;
}
