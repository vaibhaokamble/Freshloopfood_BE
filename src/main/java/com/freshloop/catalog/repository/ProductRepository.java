package com.freshloop.catalog.repository;

import com.freshloop.catalog.entity.Product;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.Repository;

public interface ProductRepository extends Repository<Product, UUID> {
    long countByStoreIdAndActiveTrue(UUID storeId);
    Product save(Product product);
    Product saveAndFlush(Product product);
    void delete(Product product);
    void flush();
    Optional<Product> findByStoreIdAndId(UUID storeId, UUID productId);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Product> findByIdAndStoreId(UUID productId, UUID storeId);

    Page<Product> findByStoreIdAndNameContainingIgnoreCaseOrStoreIdAndStockKeepingUnitContainingIgnoreCase(
            UUID nameStoreId, String name, UUID stockKeepingUnitStoreId, String stockKeepingUnit, Pageable pageable);

    Page<Product> findByStoreIdAndActiveAndNameContainingIgnoreCaseOrStoreIdAndActiveAndStockKeepingUnitContainingIgnoreCase(
            UUID nameStoreId, boolean nameActive, String name,
            UUID stockKeepingUnitStoreId, boolean stockKeepingUnitActive, String stockKeepingUnit, Pageable pageable);
}
