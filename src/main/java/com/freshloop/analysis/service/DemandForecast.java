package com.freshloop.analysis.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** Allocates one product's observed demand to its positive-stock batches in FEFO order. */
final class DemandForecast {
    static final int WINDOW_DAYS = 7;
    static final String POLICY_VERSION = "FEFO_BASELINE_V1";
    private static final int ESTIMATE_SCALE = 6;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final int observedDays;
    private final BigDecimal salesUnits;
    private final BigDecimal denominator;
    // All batches for this product share a denominator, so even recurring decimals allocate exactly.
    private BigDecimal priorExpectedNumerator = BigDecimal.ZERO;

    DemandForecast(LocalDate businessDate, LocalDate observationStart, long salesUnits) {
        this.observedDays = observationStart == null ? 0 : (int) Math.clamp(
                ChronoUnit.DAYS.between(observationStart, businessDate), 0, WINDOW_DAYS);
        this.salesUnits = BigDecimal.valueOf(salesUnits);
        this.denominator = BigDecimal.valueOf(observedDays);
    }

    record Estimate(int observedDays, String confidence, String eligibility, String reason, String band,
            BigDecimal averageDailyDemand, BigDecimal priorExpectedUnits, BigDecimal expectedUnits,
            BigDecimal surplusUnits, BigDecimal riskPercent, BigDecimal retailExposure) {}

    Estimate allocate(long quantity, int daysRemaining, BigDecimal price, boolean active, String batchStatus) {
        String eligibility = !active ? "PRODUCT_INACTIVE" : "BLOCKED".equals(batchStatus) ? "BLOCKED"
                : daysRemaining <= 0 ? "DATE_INELIGIBLE" : "ELIGIBLE";
        String confidence = observedDays == 0 ? "INSUFFICIENT_HISTORY" : observedDays < WINDOW_DAYS ? "LOW" : "BASELINE";
        if (!"ELIGIBLE".equals(eligibility) || observedDays == 0) {
            String reason = "ELIGIBLE".equals(eligibility) ? "INSUFFICIENT_HISTORY" : eligibility;
            return new Estimate(observedDays, confidence, eligibility, reason, "UNAVAILABLE",
                    null, null, null, null, null, null);
        }
        if (quantity == 0) {
            return new Estimate(observedDays, confidence, eligibility, "OUT_OF_STOCK", "NONE",
                    units(salesUnits), units(priorExpectedNumerator), BigDecimal.ZERO, BigDecimal.ZERO,
                    null, BigDecimal.ZERO);
        }

        var quantityNumerator = BigDecimal.valueOf(quantity).multiply(denominator);
        var capacityNumerator = salesUnits.multiply(BigDecimal.valueOf(daysRemaining)).subtract(priorExpectedNumerator);
        var expectedNumerator = capacityNumerator.max(BigDecimal.ZERO).min(quantityNumerator);
        var surplusNumerator = quantityNumerator.subtract(expectedNumerator);
        var percentNumerator = surplusNumerator.multiply(HUNDRED);
        String reason = observedDays == WINDOW_DAYS && salesUnits.signum() == 0 ? "ZERO_RECENT_SALES" : null;
        var estimate = new Estimate(observedDays, confidence, eligibility, reason, band(percentNumerator, quantityNumerator),
                units(salesUnits), units(priorExpectedNumerator), units(expectedNumerator), units(surplusNumerator),
                percentNumerator.divide(quantityNumerator, ESTIMATE_SCALE, RoundingMode.HALF_UP),
                surplusNumerator.multiply(price).divide(denominator, 2, RoundingMode.HALF_UP));
        priorExpectedNumerator = priorExpectedNumerator.add(expectedNumerator);
        return estimate;
    }

    private BigDecimal units(BigDecimal numerator) {
        return numerator.divide(denominator, ESTIMATE_SCALE, RoundingMode.HALF_UP);
    }

    // Compare before division so rounding a percentage to six places cannot change its band.
    private static String band(BigDecimal percentNumerator, BigDecimal denominator) {
        if (percentNumerator.signum() == 0) return "NONE";
        if (percentNumerator.compareTo(denominator.multiply(BigDecimal.valueOf(20))) <= 0) return "LOW";
        if (percentNumerator.compareTo(denominator.multiply(BigDecimal.valueOf(50))) <= 0) return "MEDIUM";
        if (percentNumerator.compareTo(denominator.multiply(BigDecimal.valueOf(80))) <= 0) return "HIGH";
        return "CRITICAL";
    }
}
