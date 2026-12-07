package com.freshloop.analysis.service;

import com.freshloop.analysis.entity.RiskSnapshot;
import com.freshloop.analysis.repository.AnalysisRunRepository;
import com.freshloop.analysis.repository.RiskSnapshotRepository;
import com.freshloop.analysis.response.AnalysisMetadata;
import com.freshloop.analysis.response.AnalysisRunResponse;
import com.freshloop.analysis.response.RiskPageResponse;
import com.freshloop.analysis.response.RiskResponse;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class RiskReviewService {
    private static final Set<String> BANDS = Set.of("NONE", "LOW", "MEDIUM", "HIGH", "CRITICAL", "UNAVAILABLE");
    private final StoreRepository storeRepository;
    private final StoreService storeService;
    private final AnalysisRunRepository analysisRunRepository;
    private final RiskSnapshotRepository riskSnapshotRepository;
    private final Clock clock;

    public AnalysisMetadata latest() {
        return metadata(currentStore());
    }

    public RiskPageResponse list(UUID productId, String band, int page, int size) {
        if (band != null && !BANDS.contains(band)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose a valid risk band.");
        }
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Choose a nonnegative page within range and a size from 1 to 100.");
        }
        var pageable = PageRequest.of(page, size, Sort.by("expiresOn", "receivedOn", "batchId"));
        var store = currentStore();
        var metadata = metadata(store);
        Page<RiskSnapshot> snapshots = metadata.lastSuccessfulRun() == null ? Page.empty(pageable)
                : snapshots(store.getId(), metadata.lastSuccessfulRun().runId(), productId, band, pageable);
        return new RiskPageResponse(metadata, snapshots.map(RiskResponse::from).getContent(), page, size,
                snapshots.getTotalElements(), snapshots.getTotalPages());
    }

    private StoreRepository.StoreReference currentStore() {
        return storeRepository.findStoreReferenceById(storeService.getStoreId()).orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first."));
    }

    private AnalysisMetadata metadata(StoreRepository.StoreReference store) {
        var today = LocalDate.ofInstant(clock.instant(), ZoneId.of(store.getTimezone()));
        var attempt = analysisRunRepository.findFirstByStoreIdOrderByAttemptOrderDesc(store.getId())
                .map(AnalysisRunResponse::from).orElse(null);
        var success = attempt;
        if (attempt != null && "FAILED".equals(attempt.status())) {
            success = analysisRunRepository.findFirstByStoreIdAndStatusOrderByAttemptOrderDesc(store.getId(), "COMPLETE")
                    .map(AnalysisRunResponse::from).orElse(null);
        }
        String freshness = "NOT_RUN";
        if (success != null) {
            freshness = success.businessDate().equals(today) && success.inputRevision() == store.getInventoryRevision()
                    ? "FRESH" : "STALE";
        }
        return new AnalysisMetadata(today, store.getTimezone(), store.getInventoryRevision(),
                attempt == null ? "NOT_RUN" : attempt.status(), freshness, success, attempt);
    }

    private Page<RiskSnapshot> snapshots(UUID storeId, UUID runId, UUID productId, String band, Pageable pageable) {
        if (productId != null && band != null) {
            return riskSnapshotRepository.findByStoreIdAndRunIdAndProductIdAndBand(storeId, runId, productId, band, pageable);
        }
        if (productId != null) {
            return riskSnapshotRepository.findByStoreIdAndRunIdAndProductId(storeId, runId, productId, pageable);
        }
        if (band != null) return riskSnapshotRepository.findByStoreIdAndRunIdAndBand(storeId, runId, band, pageable);
        return riskSnapshotRepository.findByStoreIdAndRunId(storeId, runId, pageable);
    }
}
