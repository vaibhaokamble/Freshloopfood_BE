package com.freshloop.inventory.repository;

import com.freshloop.inventory.entity.StockMovement;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface StockMovementRepository extends Repository<StockMovement, UUID> {
    StockMovement save(StockMovement stockMovement);
    Page<StockMovement> findByStoreIdAndBatchId(UUID storeId, UUID batchId, Pageable pageable);
}
