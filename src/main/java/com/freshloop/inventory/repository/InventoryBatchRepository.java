package com.freshloop.inventory.repository;

import com.freshloop.inventory.entity.InventoryBatch;
import java.util.Optional;
import java.util.List;
import java.time.LocalDate;
import org.springframework.data.domain.Sort;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

public interface InventoryBatchRepository extends Repository<InventoryBatch, UUID> {
    long countByStoreIdAndStatusAndProduct_ActiveTrueAndExpiresOnAfterAndAvailableQuantityGreaterThan(
            UUID storeId, String status, LocalDate businessDate, long minimumQuantity);
    long countByStoreIdAndStatusAndProduct_ActiveTrueAndExpiresOnAfterAndExpiresOnLessThanEqualAndAvailableQuantityGreaterThan(
            UUID storeId, String status, LocalDate businessDate, LocalDate lastNearExpiryDate, long minimumQuantity);
    @EntityGraph(attributePaths = "product")
    List<InventoryBatch> findAllByStoreIdAndAvailableQuantityGreaterThan(UUID storeId, long minimumQuantity, Sort sort);

    interface BatchReference { UUID getProductId(); }
    Optional<BatchReference> findReferenceByStoreIdAndId(UUID storeId, UUID batchId);
    List<InventoryBatch> findByStoreIdAndProductIdAndStatusAndExpiresOnAfterAndAvailableQuantityGreaterThan(
            UUID storeId, UUID productId, String status, LocalDate businessDate, long minimumQuantity, Sort sort);
    InventoryBatch saveAndFlush(InventoryBatch inventoryBatch);
    boolean existsByStoreIdAndProductIdAndBatchCode(UUID storeId, UUID productId, String batchCode);

    @EntityGraph(attributePaths = {"product", "receipt.supplier"})
    Optional<InventoryBatch> findByStoreIdAndId(UUID storeId, UUID batchId);

    @EntityGraph(attributePaths = {"product", "receipt.supplier"})
    Optional<InventoryBatch> findByStoreIdAndReceiptId(UUID storeId, UUID receiptId);

    @EntityGraph(attributePaths = {"product", "receipt.supplier"})
    Page<InventoryBatch> findByStoreIdAndAvailableQuantityGreaterThan(
            UUID storeId, long minimumQuantity, Pageable pageable);

    @EntityGraph(attributePaths = {"product", "receipt.supplier"})
    Page<InventoryBatch> findByStoreIdAndProductIdAndAvailableQuantityGreaterThan(
            UUID storeId, UUID productId, long minimumQuantity, Pageable pageable);

    @EntityGraph(attributePaths = {"product", "receipt.supplier"})
    Page<InventoryBatch> findByStoreIdAndStatusAndAvailableQuantityGreaterThan(
            UUID storeId, String status, long minimumQuantity, Pageable pageable);

    @EntityGraph(attributePaths = {"product", "receipt.supplier"})
    Page<InventoryBatch> findByStoreIdAndProductIdAndStatusAndAvailableQuantityGreaterThan(
            UUID storeId, UUID productId, String status, long minimumQuantity, Pageable pageable);
}
