package com.freshloop.analysis.service;

import com.freshloop.analysis.entity.AnalysisRun;
import com.freshloop.analysis.response.AnalysisRunResponse;
import com.freshloop.shared.error.ApiException;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class AnalysisService {
    private final AnalysisGenerationService generationService;
    private final ReentrantLock executionLock = new ReentrantLock();

    public AnalysisRunResponse run() {
        if (!executionLock.tryLock()) {
            throw new ApiException(HttpStatus.CONFLICT, "ANALYSIS_RUNNING", "An analysis is already running.");
        }
        var attempt = new AnalysisRun();
        try {
            return generationService.generate(attempt);
        } catch (ApiException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            if (attempt.getStartedAt() == null) {
                if (exception instanceof PessimisticLockingFailureException || exception instanceof QueryTimeoutException) {
                    throw new ApiException(HttpStatus.CONFLICT, "ANALYSIS_RUNNING",
                            "Inventory is busy. Try running analysis again in a moment.");
                }
                throw exception;
            }
            log.error("Analysis generation failed for store {}", attempt.getStoreId(), exception);
            try {
                generationService.recordFailure(attempt);
            } catch (RuntimeException persistenceFailure) {
                log.error("Failed to record analysis failure for store {}", attempt.getStoreId(), persistenceFailure);
            }
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "ANALYSIS_FAILED",
                    "Analysis failed. Any previous complete generation remains available.");
        } finally {
            executionLock.unlock();
        }
    }

    public boolean runScheduled(UUID storeId) {
        if (!executionLock.tryLock()) {
            log.info("Scheduled analysis skipped because another analysis is running");
            return false;
        }
        var attempt = new AnalysisRun();
        try {
            return generationService.generateScheduled(attempt, storeId) != null;
        } catch (RuntimeException exception) {
            log.error("Scheduled analysis failed for store {}", attempt.getStoreId(), exception);
            if (attempt.getStartedAt() != null) {
                try {
                    generationService.recordFailure(attempt);
                } catch (RuntimeException persistenceFailure) {
                    log.error("Failed to record scheduled analysis failure", persistenceFailure);
                }
            }
            return false;
        } finally {
            executionLock.unlock();
        }
    }
}
