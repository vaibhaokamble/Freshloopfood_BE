package com.freshloop.purchasing.controller;

import com.freshloop.purchasing.request.CreatePurchaseOrderRequest;
import com.freshloop.purchasing.request.CancelPurchaseOrderRequest;
import com.freshloop.purchasing.response.PurchaseOrderResponse;
import com.freshloop.purchasing.service.PurchaseOrderService;
import com.freshloop.purchasing.service.PurchaseOrderHistoryService;
import com.freshloop.purchasing.response.PurchaseOrderHistoryResponse;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchase-orders")
@RequiredArgsConstructor
public class PurchaseOrderController {
    private final PurchaseOrderService orders;
    private final PurchaseOrderHistoryService history;
    @PostMapping
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> create(
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CreatePurchaseOrderRequest request) {
        var result = orders.create(key, request);
        return ResponseEntity.created(URI.create("/api/v1/purchase-orders/" + result.order().id()))
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(new ApiResponse<>(201, "Purchase order created.", result.order()));
    }
    @GetMapping
    public ApiResponse<PurchaseOrderService.OrderPage> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, @RequestParam(defaultValue = "false") boolean openOnly,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) String status) {
        return new ApiResponse<>(200, "Purchase orders retrieved.", orders.list(page, size, openOnly, supplierId, status));
    }
    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<PurchaseOrderResponse>> cancel(@PathVariable UUID id,
            @RequestHeader(name = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CancelPurchaseOrderRequest request) {
        var result = orders.cancel(id, key, request);
        return ResponseEntity.ok().header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(new ApiResponse<>(200, "Unreceived quantity cancelled.", result.order()));
    }
    @GetMapping("/{id}")
    public ApiResponse<PurchaseOrderResponse> get(@PathVariable UUID id) {
        return new ApiResponse<>(200, "Purchase order retrieved.", orders.get(id));
    }
    @GetMapping("/{id}/deliveries")
    public ApiResponse<PurchaseOrderHistoryResponse> deliveries(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return new ApiResponse<>(200, "Order delivery history retrieved.", history.get(id, page, size));
    }
    @GetMapping("/{id}/audit")
    public ApiResponse<PurchaseOrderService.AuditPage> audit(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return new ApiResponse<>(200, "Purchase-order activity retrieved.", orders.audit(id, page, size));
    }
}
