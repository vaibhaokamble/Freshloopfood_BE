package com.freshloop.analysis.response;

import java.util.List;

public record RiskPageResponse(AnalysisMetadata metadata, List<RiskResponse> items, int page, int size,
        long totalElements, int totalPages) {}
