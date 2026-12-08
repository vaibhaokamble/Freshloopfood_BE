package com.freshloop.inventory.controller;

import com.freshloop.inventory.request.CreateSupplierReturnRequest;
import com.freshloop.inventory.response.SupplierReturnResponse;
import com.freshloop.inventory.service.SupplierReturnService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/batches/{batchId}/supplier-returns")
@RequiredArgsConstructor
public class SupplierReturnController {
    private final SupplierReturnService service;

    @PostMapping
    public ResponseEntity<ApiResponse<SupplierReturnResponse>> returnStock(@PathVariable UUID batchId,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CreateSupplierReturnRequest request) {
        var result = service.returnStock(batchId, key, request);
        var response = ResponseEntity.status(201);
        if (result.replayed()) response.header("Idempotency-Replayed", "true");
        return response.body(new ApiResponse<>(201, "Stock returned to supplier successfully.", result.returnRecord()));
    }

    @GetMapping
    public ApiResponse<SupplierReturnService.ReturnPage> history(@PathVariable UUID batchId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Supplier returns retrieved successfully.", service.history(batchId, page, size));
    }
}
