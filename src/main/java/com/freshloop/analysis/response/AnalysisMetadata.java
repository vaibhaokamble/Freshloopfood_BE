package com.freshloop.analysis.response;

import java.time.LocalDate;

public record AnalysisMetadata(LocalDate businessDate, String timezone, long currentRevision, String analysisState,
        String freshness, AnalysisRunResponse lastSuccessfulRun, AnalysisRunResponse lastAttempt) {}
