package com.freshloop.inventory.repository;

import com.freshloop.inventory.entity.SupplierReturn;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface SupplierReturnRepository extends Repository<SupplierReturn, UUID> {
    SupplierReturn saveAndFlush(SupplierReturn supplierReturn);
    Page<SupplierReturn> findByStoreIdAndBatchId(UUID storeId, UUID batchId, Pageable pageable);
}
