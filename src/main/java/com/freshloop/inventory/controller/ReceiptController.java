package com.freshloop.inventory.controller;

import com.freshloop.inventory.request.CreateReceiptRequest;
import com.freshloop.inventory.response.ReceiptResponse;
import com.freshloop.inventory.service.ReceivingService;
import com.freshloop.inventory.service.ReceivingService.ReceivingContext;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/receipts")
@RequiredArgsConstructor
public class ReceiptController {
    private final ReceivingService receivingService;

    @PostMapping
    public ResponseEntity<ApiResponse<ReceiptResponse>> receiveStock(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateReceiptRequest createReceiptRequest) {
        var result = receivingService.receiveStock(idempotencyKey, createReceiptRequest);
        return ResponseEntity.created(URI.create("/api/v1/receipts/" + result.receiptResponse().receiptId()))
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(new ApiResponse<>(201, "Stock received successfully.", result.receiptResponse()));
    }

    @GetMapping("/context")
    public ApiResponse<ReceivingContext> getReceivingContext() {
        return new ApiResponse<>(200, "Receiving context retrieved successfully.", receivingService.getReceivingContext());
    }

    @GetMapping("/{receiptId}")
    public ApiResponse<ReceiptResponse> getReceipt(@PathVariable UUID receiptId) {
        return new ApiResponse<>(200, "Receipt retrieved successfully.", receivingService.getReceipt(receiptId));
    }
}
