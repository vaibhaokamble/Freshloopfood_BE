package com.freshloop.alert.controller;

import com.freshloop.alert.request.ReviewAlertRequest;
import com.freshloop.alert.response.AlertPageResponse;
import com.freshloop.alert.response.AlertResponse;
import com.freshloop.alert.response.AlertReviewHistoryResponse;
import com.freshloop.alert.service.AlertReviewService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/alerts")
@RequiredArgsConstructor
public class AlertController {
    private final AlertReviewService alertReviewService;

    @GetMapping
    public ApiResponse<AlertPageResponse> listAlerts(@RequestParam(required = false) UUID batchId,
            @RequestParam(required = false) String type, @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean includeClosed,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Alerts retrieved.",
                alertReviewService.list(batchId, type, status, includeClosed, page, size));
    }

    @PatchMapping("/{alertId}/review")
    public ApiResponse<AlertResponse> reviewAlert(@PathVariable UUID alertId,
            @Valid @RequestBody ReviewAlertRequest reviewAlertRequest) {
        return new ApiResponse<>(200, "Alert reviewed.", alertReviewService.review(alertId, reviewAlertRequest));
    }

    @GetMapping("/{alertId}/history")
    public ApiResponse<AlertReviewHistoryResponse> getAlertHistory(@PathVariable UUID alertId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Alert review history retrieved.",
                alertReviewService.history(alertId, page, size));
    }
}
