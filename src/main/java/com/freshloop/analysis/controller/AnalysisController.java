package com.freshloop.analysis.controller;

import com.freshloop.analysis.request.RunAnalysisRequest;
import com.freshloop.analysis.response.AnalysisMetadata;
import com.freshloop.analysis.response.AnalysisRunResponse;
import com.freshloop.analysis.response.RiskPageResponse;
import com.freshloop.analysis.service.AnalysisService;
import com.freshloop.analysis.service.RiskReviewService;
import com.freshloop.shared.response.ApiResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AnalysisController {
    private final AnalysisService analysisService;
    private final RiskReviewService riskReviewService;

    @PostMapping("/analysis-runs")
    public ResponseEntity<ApiResponse<AnalysisRunResponse>> runAnalysis(@RequestBody RunAnalysisRequest runAnalysisRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new ApiResponse<>(201, "Risk analysis completed.", analysisService.run()));
    }

    @GetMapping("/analysis-runs/latest")
    public ApiResponse<AnalysisMetadata> getLatestAnalysis() {
        return new ApiResponse<>(200, "Analysis metadata retrieved.", riskReviewService.latest());
    }

    @GetMapping("/risk")
    public ApiResponse<RiskPageResponse> listRiskSnapshots(@RequestParam(required = false) UUID productId,
            @RequestParam(required = false) String band, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Risk snapshots retrieved.", riskReviewService.list(productId, band, page, size));
    }
}
