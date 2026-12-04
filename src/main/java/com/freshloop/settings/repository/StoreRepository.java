package com.freshloop.settings.repository;

import com.freshloop.settings.entity.Store;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface StoreRepository extends Repository<Store, UUID> {
    Optional<Store> findFirstByOrderByCreatedAtAscIdAsc();
}
