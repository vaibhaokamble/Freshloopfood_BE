package com.freshloop.waste.controller;

import com.freshloop.shared.response.ApiResponse;
import com.freshloop.waste.request.CreateWasteRequest;
import com.freshloop.waste.response.WastePageResponse;
import com.freshloop.waste.response.WasteResponse;
import com.freshloop.waste.service.WasteService;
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
@RequestMapping("/api/v1/waste")
@RequiredArgsConstructor
public class WasteController {
    private final WasteService wasteService;

    @PostMapping
    public ResponseEntity<ApiResponse<WasteResponse>> recordWaste(
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateWasteRequest createWasteRequest) {
        var result = wasteService.recordWaste(idempotencyKey, createWasteRequest);
        return ResponseEntity.created(URI.create("/api/v1/waste/" + result.wasteResponse().id()))
                .header("Idempotency-Replayed", Boolean.toString(result.replayed()))
                .body(new ApiResponse<>(201, "Waste recorded successfully.", result.wasteResponse()));
    }

    @GetMapping("/{wasteEventId}")
    public ApiResponse<WasteResponse> getWaste(@PathVariable UUID wasteEventId) {
        return new ApiResponse<>(200, "Waste event retrieved successfully.", wasteService.getWaste(wasteEventId));
    }

    @GetMapping
    public ApiResponse<WastePageResponse> listWaste(@RequestParam(required = false) UUID productId,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return new ApiResponse<>(200, "Waste events retrieved successfully.",
                wasteService.listWaste(productId, from, to, page, size));
    }
}
