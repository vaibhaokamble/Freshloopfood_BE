package com.freshloop.purchasing.repository;

import com.freshloop.purchasing.entity.PurchaseOrder;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface PurchaseOrderRepository extends Repository<PurchaseOrder, UUID> {
    PurchaseOrder saveAndFlush(PurchaseOrder order);
    boolean existsByStoreIdAndReference(UUID storeId, String reference);
    Optional<PurchaseOrder> findByStoreIdAndId(UUID storeId, UUID id);
    @Query("select p.productId from PurchaseOrder p where p.storeId=:storeId and p.id=:id")
    Optional<UUID> findProductId(UUID storeId, UUID id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PurchaseOrder p where p.storeId=:storeId and p.id=:id")
    Optional<PurchaseOrder> findLockedByStoreIdAndId(UUID storeId, UUID id);
    @Query("select p from PurchaseOrder p where p.storeId=:storeId and (:openOnly=false or (p.cancelledAt is null and p.receivedQuantity < p.orderedQuantity)) "
            + "and (:supplierId is null or p.supplierId=:supplierId) "
            + "and (:status is null or (:status='OPEN' and p.cancelledAt is null and p.receivedQuantity=0) "
            + "or (:status='PARTIALLY_RECEIVED' and p.cancelledAt is null and p.receivedQuantity>0 and p.receivedQuantity<p.orderedQuantity) "
            + "or (:status='RECEIVED' and p.receivedQuantity=p.orderedQuantity) "
            + "or (:status='CANCELLED' and p.cancelledAt is not null))")
    Page<PurchaseOrder> findOrders(UUID storeId, boolean openOnly, UUID supplierId, String status, Pageable pageable);
    @Query("select count(p) from PurchaseOrder p where p.storeId=:storeId and p.cancelledAt is null and p.receivedQuantity < p.orderedQuantity")
    long countOpenOrders(UUID storeId);
    @Query("select count(p) from PurchaseOrder p where p.storeId=:storeId and p.cancelledAt is null and p.receivedQuantity > 0 and p.receivedQuantity < p.orderedQuantity")
    long countPartiallyReceivedOrders(UUID storeId);
    @Query("select coalesce(sum(p.orderedQuantity - p.receivedQuantity), 0) from PurchaseOrder p where p.storeId=:storeId and p.cancelledAt is null and p.receivedQuantity < p.orderedQuantity")
    long sumOutstandingQuantity(UUID storeId);
}
