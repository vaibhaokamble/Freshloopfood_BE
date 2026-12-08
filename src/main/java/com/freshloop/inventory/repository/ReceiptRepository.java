package com.freshloop.inventory.repository;

import com.freshloop.inventory.entity.Receipt;
import java.util.Optional;
import java.util.UUID;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

public interface ReceiptRepository extends Repository<Receipt, UUID> {
    Receipt saveAndFlush(Receipt receipt);
    Optional<Receipt> findByStoreIdAndId(UUID storeId, UUID receiptId);

    interface OrderDelivery {
        UUID getReceiptId();
        UUID getBatchId();
        String getBatchCode();
        long getQuantity();
        BigDecimal getUnitCost();
        LocalDate getReceivedOn();
        LocalDate getExpiresOn();
        Instant getCreatedAt();
        String getActorUsername();
    }

    @Query(value = """
            select r.id as receiptId, b.id as batchId, r.batchCode as batchCode,
                   r.quantity as quantity, r.unitCost as unitCost, r.receivedOn as receivedOn,
                   r.expiresOn as expiresOn, r.createdAt as createdAt, a.username as actorUsername
            from Receipt r join InventoryBatch b on b.storeId=r.storeId and b.receiptId=r.id
            join AppUser a on a.storeId=r.storeId and a.id=r.createdBy
            where r.storeId=:storeId and r.purchaseOrderId=:orderId
            order by r.receivedOn desc, r.createdAt desc, r.id desc
            """, countQuery = """
            select count(r) from Receipt r
            join InventoryBatch b on b.storeId=r.storeId and b.receiptId=r.id
            join AppUser a on a.storeId=r.storeId and a.id=r.createdBy
            where r.storeId=:storeId and r.purchaseOrderId=:orderId
            """)
    Page<OrderDelivery> findOrderDeliveries(UUID storeId, UUID orderId, Pageable pageable);
}
