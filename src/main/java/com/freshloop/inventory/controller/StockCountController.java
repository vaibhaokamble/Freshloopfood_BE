package com.freshloop.inventory.controller;

import com.freshloop.inventory.request.CreateStockCountRequest;
import com.freshloop.inventory.response.StockCountResponse;
import com.freshloop.inventory.service.StockCountService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/batches/{batchId}/stock-counts")
@RequiredArgsConstructor
public class StockCountController {
    private final StockCountService service;

    @PostMapping
    public ResponseEntity<ApiResponse<StockCountResponse>> reconcile(@PathVariable UUID batchId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CreateStockCountRequest request) {
        var result = service.reconcile(batchId, key, request);
        var response = ResponseEntity.status(201);
        if (result.replayed()) response.header("Idempotency-Replayed", "true");
        return response.body(new ApiResponse<>(201, "Stock count recorded successfully.", result.count()));
    }

    @GetMapping
    public ApiResponse<StockCountService.CountPage> history(@PathVariable UUID batchId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Stock counts retrieved successfully.", service.history(batchId, page, size));
    }
}
