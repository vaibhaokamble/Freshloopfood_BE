package com.freshloop.sales.response;

import java.time.Instant;
import java.time.LocalDate;

public record SaleAvailabilityResponse(String productId, String productName, String unit,
        String unitPrice, long saleableQuantity, LocalDate businessDate, String timezone, Instant observedAt) {
}
