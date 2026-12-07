package com.freshloop.settings.repository;

import com.freshloop.settings.entity.Store;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface StoreRepository extends Repository<Store, UUID> {
    interface StoreReference {
        UUID getId();
        String getName();
        String getTimezone();
        long getInventoryRevision();
        int getNearExpiryDays();
    }
    Optional<StoreReference> findFirstByOrderByCreatedAtAscIdAsc();
    Optional<StoreReference> findStoreReferenceById(UUID storeId);
    List<StoreReference> findAllByOrderByCreatedAtAscIdAsc();
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Store> findById(UUID storeId);
    Store saveAndFlush(Store store);
}
