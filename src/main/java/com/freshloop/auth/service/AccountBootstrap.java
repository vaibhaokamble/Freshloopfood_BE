package com.freshloop.auth.service;

import com.freshloop.auth.entity.AppUser;
import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.settings.repository.StoreRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class AccountBootstrap implements ApplicationRunner {
    private final AppUserRepository appUserRepository;
    private final StoreRepository storeRepository;
    private final PasswordEncoder passwordEncoder;
    @Value("${FRESHLOOP_ADMIN_PASSWORD:}") private String adminPassword;
    @Value("${FRESHLOOP_MANAGER_PASSWORD:}") private String managerPassword;
    @Value("${FRESHLOOP_CLERK_PASSWORD:}") private String clerkPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        var store = storeRepository.findFirstByOrderByCreatedAtAscIdAsc().orElseThrow();
        createIfConfigured(store.getId(), "admin", "ADMIN", adminPassword);
        createIfConfigured(store.getId(), "manager", "MANAGER", managerPassword);
        createIfConfigured(store.getId(), "clerk", "CLERK", clerkPassword);
    }

    private void createIfConfigured(UUID storeId, String username, String role, String password) {
        if (password.isBlank() || appUserRepository.existsByUsername(username)) return;
        var user = new AppUser();
        user.setId(UUID.randomUUID());
        user.setStoreId(storeId);
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setActive(true);
        appUserRepository.save(user);
    }
}
