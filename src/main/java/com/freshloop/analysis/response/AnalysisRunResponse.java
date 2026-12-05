package com.freshloop.analysis.response;

import com.freshloop.analysis.entity.AnalysisRun;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AnalysisRunResponse(UUID runId, LocalDate businessDate, String status, Instant startedAt,
        Instant completedAt, long inputRevision, int batchCount, LocalDate windowStart, LocalDate windowEndExclusive,
        String policyVersion, String errorCode) {
    public static AnalysisRunResponse from(AnalysisRun run) {
        return new AnalysisRunResponse(run.getId(), run.getBusinessDate(), run.getStatus(), run.getStartedAt(),
                run.getCompletedAt(), run.getInputRevision(), run.getBatchCount(), run.getWindowStart(),
                run.getWindowEndExclusive(), run.getPolicyVersion(), run.getErrorCode());
    }
}
