package com.freshloop.auth.repository;

import com.freshloop.auth.entity.AppUser;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface AppUserRepository extends Repository<AppUser, UUID> {
    Optional<AppUser> findByUsername(String username);
    Optional<AppUser> findByEmail(String email);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<AppUser> findLockedByEmail(String email);
    Optional<AppUser> findById(UUID id);
    @org.springframework.data.jpa.repository.Query("select u from AppUser u where u.storeId=:storeId and u.passwordHash <> '!disabled!'")
    org.springframework.data.domain.Page<AppUser> findStoreMembers(
            UUID storeId, org.springframework.data.domain.Pageable pageable);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    Optional<AppUser> findLockedByStoreIdAndId(UUID storeId, UUID id);
    boolean existsByUsername(String username);
    boolean existsByEmail(String email);
    AppUser save(AppUser appUser);
    AppUser saveAndFlush(AppUser appUser);
}
