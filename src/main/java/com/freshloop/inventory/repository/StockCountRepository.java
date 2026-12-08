package com.freshloop.inventory.repository;

import com.freshloop.inventory.entity.StockCount;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface StockCountRepository extends Repository<StockCount, UUID> {
    StockCount saveAndFlush(StockCount count);
    Page<StockCount> findByStoreIdAndBatchId(UUID storeId, UUID batchId, Pageable pageable);
}
