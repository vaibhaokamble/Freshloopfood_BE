package com.freshloop.inventory.repository;

import com.freshloop.inventory.entity.Receipt;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface ReceiptRepository extends Repository<Receipt, UUID> {
    Receipt saveAndFlush(Receipt receipt);
    Optional<Receipt> findByStoreIdAndId(UUID storeId, UUID receiptId);
}
