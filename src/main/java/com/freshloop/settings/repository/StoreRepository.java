package com.freshloop.settings.repository;

import com.freshloop.settings.entity.Store;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface StoreRepository extends Repository<Store, UUID> {
    interface StoreReference {
        UUID getId();
        String getTimezone();
        long getInventoryRevision();
        int getNearExpiryDays();
    }
    Optional<StoreReference> findFirstByOrderByCreatedAtAscIdAsc();
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Store> findById(UUID storeId);
    Store saveAndFlush(Store store);
}
