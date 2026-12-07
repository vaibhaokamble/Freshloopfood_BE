package com.freshloop.auth.service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public record AuthenticatedUser(UUID id, UUID storeId, String username, String password,
        String role, boolean enabled, long sessionVersion) implements UserDetails {
    public AuthenticatedUser(UUID id, UUID storeId, String username, String password, String role, boolean enabled) {
        this(id, storeId, username, password, role, enabled, 0);
    }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
    @Override public String getPassword() { return password; }
    @Override public String getUsername() { return username; }
    @Override public boolean isEnabled() { return enabled; }
}
