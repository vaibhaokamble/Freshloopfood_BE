package com.freshloop.shared.idempotency.repository;

import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface IdempotencyRecordRepository extends Repository<IdempotencyRecord, UUID> {
    IdempotencyRecord saveAndFlush(IdempotencyRecord idempotencyRecord);
    Optional<IdempotencyRecord> findByStoreIdAndUserIdAndOperationAndRequestKey(
            UUID storeId, UUID userId, String operation, String requestKey);
}
