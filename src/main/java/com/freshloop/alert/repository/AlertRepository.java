package com.freshloop.alert.repository;

import com.freshloop.alert.entity.Alert;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.Repository;

public interface AlertRepository extends Repository<Alert, UUID> {
    long countByStoreIdAndConditionActiveTrueAndStatusIn(UUID storeId, Collection<String> statuses);
    Alert saveAndFlush(Alert alert);
    List<Alert> findByStoreIdAndConditionActiveTrue(UUID storeId);
    Optional<Alert> findFirstByStoreIdAndBatchIdAndTypeOrderByEpisodeDesc(UUID storeId, UUID batchId, String type);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Alert> findByStoreIdAndId(UUID storeId, UUID id);
    Optional<Alert> findFirstByStoreIdAndId(UUID storeId, UUID id);
    Page<Alert> findByStoreIdAndBatchId(UUID storeId, UUID batchId, Pageable pageable);
    Page<Alert> findByStoreIdAndBatchIdAndType(UUID storeId, UUID batchId, String type, Pageable pageable);
    Page<Alert> findByStoreIdAndBatchIdAndStatus(UUID storeId, UUID batchId, String status, Pageable pageable);
    Page<Alert> findByStoreIdAndBatchIdAndTypeAndStatus(UUID storeId, UUID batchId, String type, String status, Pageable pageable);
    Page<Alert> findByStoreId(UUID storeId, Pageable pageable);
    Page<Alert> findByStoreIdAndType(UUID storeId, String type, Pageable pageable);
    Page<Alert> findByStoreIdAndStatus(UUID storeId, String status, Pageable pageable);
    Page<Alert> findByStoreIdAndTypeAndStatus(UUID storeId, String type, String status, Pageable pageable);
    Page<Alert> findByStoreIdAndConditionActiveTrue(UUID storeId, Pageable pageable);
    Page<Alert> findByStoreIdAndConditionActiveTrueAndType(UUID storeId, String type, Pageable pageable);
    Page<Alert> findByStoreIdAndConditionActiveTrueAndStatus(UUID storeId, String status, Pageable pageable);
    Page<Alert> findByStoreIdAndConditionActiveTrueAndTypeAndStatus(UUID storeId, String type, String status, Pageable pageable);
}
