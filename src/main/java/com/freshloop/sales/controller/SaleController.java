package com.freshloop.sales.controller;

import com.freshloop.sales.request.CreateSaleRequest;
import com.freshloop.sales.response.SaleAvailabilityResponse;
import com.freshloop.sales.response.SalePageResponse;
import com.freshloop.sales.response.SaleResponse;
import com.freshloop.sales.service.SaleService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sales")
@RequiredArgsConstructor
public class SaleController {
    private final SaleService saleService;

    @PostMapping
    public ResponseEntity<ApiResponse<SaleResponse>> recordSale(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateSaleRequest createSaleRequest) {
        var result = saleService.recordSale(idempotencyKey, createSaleRequest);
        return ResponseEntity.created(URI.create("/api/v1/sales/"+result.saleResponse().id()))
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(new ApiResponse<>(201,"Sale recorded successfully.",result.saleResponse()));
    }

    @GetMapping("/{saleId}")
    public ApiResponse<SaleResponse> getSale(@PathVariable UUID saleId) {
        return new ApiResponse<>(200,"Sale retrieved successfully.",saleService.getSale(saleId));
    }

    @GetMapping("/availability")
    public ApiResponse<SaleAvailabilityResponse> getAvailability(@RequestParam UUID productId) {
        return new ApiResponse<>(200,"Sale availability retrieved successfully.",saleService.getAvailability(productId));
    }

    @GetMapping
    public ApiResponse<SalePageResponse> listSales(@RequestParam(required = false) UUID productId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200,"Sales retrieved successfully.",saleService.listSales(productId,from,to,page,size));
    }
}
