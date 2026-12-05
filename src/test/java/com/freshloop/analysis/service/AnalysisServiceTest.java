package com.freshloop.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import com.freshloop.analysis.entity.AnalysisRun;
import com.freshloop.analysis.response.AnalysisRunResponse;
import com.freshloop.shared.error.ApiException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;

class AnalysisServiceTest {
    private static class TimedOutGeneration extends AnalysisGenerationService {
        private final boolean inputsCaptured;
        private int failureCount;
        TimedOutGeneration(boolean inputsCaptured) {
            super(null, null, null, null, null, null, null, null, null, null, null);
            this.inputsCaptured = inputsCaptured;
        }
        @Override public AnalysisRunResponse generate(AnalysisRun attempt) {
            if (inputsCaptured) attempt.setStartedAt(Instant.EPOCH);
            throw new QueryTimeoutException("Intentional timeout");
        }
        @Override public void recordFailure(AnalysisRun attempt) { failureCount++; }
    }
    @Test void timeoutBeforeInputCaptureReturnsConflictWithoutRecordingFailure() {
        var generation = new TimedOutGeneration(false);
        assertThatThrownBy(new AnalysisService(generation)::run).isInstanceOfSatisfying(ApiException.class, exception -> {
            assertThat(exception.getStatus()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(exception.getCode()).isEqualTo("ANALYSIS_RUNNING");
        });
        assertThat(generation.failureCount).isZero();
    }
    @Test void timeoutAfterInputCaptureRecordsFailure() {
        var generation = new TimedOutGeneration(true);
        assertThatThrownBy(new AnalysisService(generation)::run).isInstanceOfSatisfying(ApiException.class, exception -> {
            assertThat(exception.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(exception.getCode()).isEqualTo("ANALYSIS_FAILED");
        });
        assertThat(generation.failureCount).isEqualTo(1);
    }
}
