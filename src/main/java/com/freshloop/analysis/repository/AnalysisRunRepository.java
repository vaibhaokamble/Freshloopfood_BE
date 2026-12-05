package com.freshloop.analysis.repository;

import com.freshloop.analysis.entity.AnalysisRun;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

public interface AnalysisRunRepository extends Repository<AnalysisRun, UUID> {
    boolean existsByStoreIdAndBusinessDateAndStatus(UUID storeId, java.time.LocalDate businessDate, String status);
    AnalysisRun saveAndFlush(AnalysisRun run);
    Optional<AnalysisRun> findFirstByStoreIdOrderByAttemptOrderDesc(UUID storeId);
    Optional<AnalysisRun> findFirstByStoreIdAndStatusOrderByAttemptOrderDesc(UUID storeId, String status);
}
