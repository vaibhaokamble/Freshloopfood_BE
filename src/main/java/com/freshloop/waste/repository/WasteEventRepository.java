package com.freshloop.waste.repository;

import com.freshloop.waste.entity.WasteEvent;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface WasteEventRepository extends Repository<WasteEvent, UUID> {
    List<WasteEvent> findAllByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
            UUID storeId, Instant from, Instant to);
    WasteEvent saveAndFlush(WasteEvent wasteEvent);

    Optional<WasteEvent> findByStoreIdAndId(UUID storeId, UUID wasteEventId);

    Page<WasteEvent> findByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID storeId, Instant from, Instant to, Pageable pageable);

    Page<WasteEvent> findByStoreIdAndProductIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID storeId, UUID productId, Instant from, Instant to, Pageable pageable);
}
