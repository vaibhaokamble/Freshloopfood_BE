package com.freshloop.auth.repository;

import com.freshloop.auth.entity.AccountInvitation;
import java.util.Optional;
import java.util.UUID;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface AccountInvitationRepository extends Repository<AccountInvitation, UUID> {
    AccountInvitation save(AccountInvitation invitation);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AccountInvitation> findByTokenHash(String hash);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<AccountInvitation> findByStoreIdAndId(UUID storeId, UUID id);
    org.springframework.data.domain.Page<AccountInvitation> findByStoreId(
            UUID storeId, org.springframework.data.domain.Pageable pageable);
}
