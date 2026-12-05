package com.freshloop.analysis.response;

import com.freshloop.analysis.entity.RiskSnapshot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record RiskResponse(UUID batchId, UUID productId, String productName, String sku, String unit,
        boolean productActive, String batchCode, String batchStatus, LocalDate receivedOn, LocalDate expiresOn,
        long quantity, int daysRemaining, LocalDate observationStartDate, int observedDays, long salesUnits,
        String sellingPrice, String averageDailyDemand, String priorExpectedUnits, String expectedUnits,
        String surplusUnits, String riskPercent, String retailExposure, String band, String confidence,
        String eligibility, String reason) {
    public static RiskResponse from(RiskSnapshot snapshot) {
        return new RiskResponse(snapshot.getBatchId(), snapshot.getProductId(), snapshot.getProductName(),
                snapshot.getSku(), snapshot.getUnit(), snapshot.isProductActive(), snapshot.getBatchCode(),
                snapshot.getBatchStatus(), snapshot.getReceivedOn(), snapshot.getExpiresOn(), snapshot.getQuantity(),
                snapshot.getDaysRemaining(), snapshot.getObservationStartDate(), snapshot.getObservedDays(),
                snapshot.getSalesUnits(), decimal(snapshot.getSellingPrice()), decimal(snapshot.getAverageDailyDemand()),
                decimal(snapshot.getPriorExpectedUnits()), decimal(snapshot.getExpectedUnits()),
                decimal(snapshot.getSurplusUnits()), decimal(snapshot.getRiskPercent()), decimal(snapshot.getRetailExposure()),
                snapshot.getBand(), snapshot.getConfidence(), snapshot.getEligibility(), snapshot.getReason());
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.toPlainString();
    }
}
