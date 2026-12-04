package com.freshloop.supplier.repository;

import com.freshloop.supplier.entity.Supplier;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface SupplierRepository extends Repository<Supplier, UUID> {
    Supplier saveAndFlush(Supplier supplier);
    Optional<Supplier> findByStoreIdAndId(UUID storeId, UUID supplierId);
    Page<Supplier> findByStoreIdAndNameContainingIgnoreCase(UUID storeId, String name, Pageable pageable);
}
