package com.freshloop.analysis.repository;

import com.freshloop.analysis.entity.RiskSnapshot;
import java.util.UUID;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface RiskSnapshotRepository extends Repository<RiskSnapshot, UUID> {
    List<RiskSnapshot> findAllByStoreIdAndRunIdAndRetailExposureIsNotNull(UUID storeId, UUID runId);
    RiskSnapshot save(RiskSnapshot snapshot);
    Page<RiskSnapshot> findByStoreIdAndRunId(UUID storeId, UUID runId, Pageable pageable);
    Page<RiskSnapshot> findByStoreIdAndRunIdAndProductId(UUID storeId, UUID runId, UUID productId, Pageable pageable);
    Page<RiskSnapshot> findByStoreIdAndRunIdAndBand(UUID storeId, UUID runId, String band, Pageable pageable);
    Page<RiskSnapshot> findByStoreIdAndRunIdAndProductIdAndBand(UUID storeId, UUID runId, UUID productId,
            String band, Pageable pageable);
}
