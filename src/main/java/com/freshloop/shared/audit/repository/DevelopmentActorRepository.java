package com.freshloop.shared.audit.repository;

import com.freshloop.shared.audit.entity.DevelopmentActor;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface DevelopmentActorRepository extends Repository<DevelopmentActor, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DevelopmentActor> findByStoreIdAndUsername(UUID storeId, String username);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DevelopmentActor> findByStoreIdAndId(UUID storeId, UUID id);
}
