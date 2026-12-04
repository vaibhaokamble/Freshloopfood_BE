package com.freshloop.supplier.repository;

import com.freshloop.supplier.entity.Supplier;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;

public interface SupplierRepository extends Repository<Supplier, UUID> {
    Supplier saveAndFlush(Supplier supplier);
    void delete(Supplier supplier);
    void flush();
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Supplier> findSupplierByIdAndStoreId(UUID supplierId, UUID storeId);
    Optional<Supplier> findByStoreIdAndId(UUID storeId, UUID supplierId);
    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<Supplier> findByIdAndStoreId(UUID supplierId, UUID storeId);
    Page<Supplier> findByStoreIdAndNameContainingIgnoreCase(UUID storeId, String name, Pageable pageable);
}
