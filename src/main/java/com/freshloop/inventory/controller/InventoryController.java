package com.freshloop.inventory.controller;

import com.freshloop.inventory.response.BatchPageResponse;
import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.inventory.response.BatchResponse;
import com.freshloop.inventory.response.MovementPageResponse;
import com.freshloop.inventory.service.InventoryService;
import com.freshloop.inventory.service.BatchStatusService;
import com.freshloop.inventory.request.UpdateBatchStatusRequest;
import com.freshloop.inventory.response.BatchStatusChangePageResponse;
import jakarta.validation.Valid;
import com.freshloop.shared.response.ApiResponse;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/batches")
@RequiredArgsConstructor
public class InventoryController {
    private final InventoryService inventoryService;
    private final BatchStatusService batchStatusService;
    private final CurrentActorService currentActorService;

    private boolean clerk() {
        return currentActorService.authenticatedUser().map(user -> "CLERK".equals(user.role())).orElse(false);
    }

    @GetMapping
    public ApiResponse<BatchPageResponse> listBatches(
            @RequestParam(required = false) UUID productId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean includeEmpty,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = inventoryService.listBatches(productId, status, includeEmpty, page, size);
        if (clerk()) result = new BatchPageResponse(result.items().stream().map(BatchResponse::withoutCost).toList(),
                result.page(), result.size(), result.totalElements(), result.totalPages());
        return new ApiResponse<>(200, "Batches retrieved successfully.", result);
    }

    @GetMapping("/{batchId}")
    public ApiResponse<BatchResponse> getBatch(@PathVariable UUID batchId) {
        var result = inventoryService.getBatch(batchId);
        return new ApiResponse<>(200, "Batch retrieved successfully.", clerk() ? result.withoutCost() : result);
    }

    @GetMapping("/{batchId}/movements")
    public ApiResponse<MovementPageResponse> getMovements(@PathVariable UUID batchId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Stock movements retrieved successfully.",
                inventoryService.getMovements(batchId, page, size));
    }

    @PatchMapping("/{batchId}/status")
    public ApiResponse<BatchResponse> updateBatchStatus(@PathVariable UUID batchId,
            @Valid @RequestBody UpdateBatchStatusRequest updateBatchStatusRequest) {
        return new ApiResponse<>(200, "Batch status reviewed successfully.", batchStatusService.updateBatchStatus(batchId, updateBatchStatusRequest));
    }

    @GetMapping("/{batchId}/status-changes")
    public ApiResponse<BatchStatusChangePageResponse> getStatusChanges(@PathVariable UUID batchId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Batch status reviews retrieved successfully.", inventoryService.getStatusChanges(batchId, page, size));
    }
}
