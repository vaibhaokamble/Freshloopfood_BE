package com.freshloop.analysis.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DemandForecastTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);
    private static final BigDecimal PRICE = new BigDecimal("30.00");

    @Test
    void calculatesSingleBatchExampleFromSevenCompleteDays() {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(60), 84);
        var estimate = forecast.allocate(100, 5, PRICE, true, "ACTIVE");
        assertThat(estimate.observedDays()).isEqualTo(7);
        assertThat(estimate.confidence()).isEqualTo("BASELINE");
        assertThat(estimate.averageDailyDemand()).isEqualByComparingTo("12");
        assertThat(estimate.expectedUnits()).isEqualByComparingTo("60");
        assertThat(estimate.surplusUnits()).isEqualByComparingTo("40");
        assertThat(estimate.riskPercent()).isEqualByComparingTo("40");
        assertThat(estimate.retailExposure()).isEqualByComparingTo("1200.00");
    }

    @Test
    void allocatesCumulativeDemandOnceAcrossEligibleLots() {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(7), 84);
        var first = forecast.allocate(40, 2, PRICE, true, "ACTIVE");
        var blocked = forecast.allocate(100, 3, PRICE, true, "BLOCKED");
        var second = forecast.allocate(60, 5, PRICE, true, "ACTIVE");
        assertThat(first.expectedUnits()).isEqualByComparingTo("24");
        assertThat(first.surplusUnits()).isEqualByComparingTo("16");
        assertThat(blocked.reason()).isEqualTo("BLOCKED");
        assertThat(blocked.expectedUnits()).isNull();
        assertThat(second.priorExpectedUnits()).isEqualByComparingTo("24");
        assertThat(second.expectedUnits()).isEqualByComparingTo("36");
        assertThat(second.surplusUnits()).isEqualByComparingTo("24");
        assertThat(first.retailExposure().add(second.retailExposure())).isEqualByComparingTo("1200");
    }

    @Test
    void recurringDecimalsDoNotFeedRoundingBackIntoAllocation() {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(3), 1);
        var first = forecast.allocate(10, 1, PRICE, true, "ACTIVE");
        var second = forecast.allocate(10, 2, PRICE, true, "ACTIVE");
        var third = forecast.allocate(10, 3, PRICE, true, "ACTIVE");
        assertThat(first.confidence()).isEqualTo("LOW");
        assertThat(first.averageDailyDemand()).isEqualByComparingTo("0.333333");
        assertThat(first.expectedUnits()).isEqualByComparingTo("0.333333");
        assertThat(second.expectedUnits()).isEqualByComparingTo("0.333333");
        assertThat(third.priorExpectedUnits()).isEqualByComparingTo("0.666667");
        assertThat(third.expectedUnits()).isEqualByComparingTo("0.333333");
        assertThat(third.retailExposure()).isEqualByComparingTo("290.00");
    }

    @ParameterizedTest
    @CsvSource({"100,NONE", "99,LOW", "80,LOW", "79,MEDIUM", "50,MEDIUM", "49,HIGH", "20,HIGH", "19,CRITICAL"})
    void classifiesInclusiveBoundariesAndTheNextPercentage(int unitsPerDay, String band) {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(7), 7L * unitsPerDay);
        assertThat(forecast.allocate(100, 1, PRICE, true, "ACTIVE").band()).isEqualTo(band);
    }

    @Test
    void zeroCompleteDaysHasNoNumericalForecast() {
        var forecast = new DemandForecast(TODAY, TODAY, 0);
        var estimate = forecast.allocate(100, 1, PRICE, true, "ACTIVE");
        assertThat(estimate.observedDays()).isZero();
        assertThat(estimate.band()).isEqualTo("UNAVAILABLE");
        assertThat(estimate.reason()).isEqualTo("INSUFFICIENT_HISTORY");
        assertThat(estimate.confidence()).isEqualTo("INSUFFICIENT_HISTORY");
        assertThat(estimate.averageDailyDemand()).isNull();
        assertThat(estimate.priorExpectedUnits()).isNull();
        assertThat(estimate.expectedUnits()).isNull();
        assertThat(estimate.surplusUnits()).isNull();
        assertThat(estimate.riskPercent()).isNull();
        assertThat(estimate.retailExposure()).isNull();
    }

    @Test
    void completeZeroSalesWindowHasFullSurplusWithExplanation() {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(7), 0);
        var estimate = forecast.allocate(10, 5, PRICE, true, "ACTIVE");
        assertThat(estimate.reason()).isEqualTo("ZERO_RECENT_SALES");
        assertThat(estimate.confidence()).isEqualTo("BASELINE");
        assertThat(estimate.averageDailyDemand()).isEqualByComparingTo("0");
        assertThat(estimate.riskPercent()).isEqualByComparingTo("100");
        assertThat(estimate.retailExposure()).isEqualByComparingTo("300.00");
    }

    @Test
    void zeroStockIsExplainableWithoutDividingByZero() {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(7), 14);
        var estimate = forecast.allocate(0, 5, PRICE, true, "ACTIVE");
        assertThat(estimate.eligibility()).isEqualTo("ELIGIBLE");
        assertThat(estimate.reason()).isEqualTo("OUT_OF_STOCK");
        assertThat(estimate.band()).isEqualTo("NONE");
        assertThat(estimate.expectedUnits()).isZero();
        assertThat(estimate.surplusUnits()).isZero();
        assertThat(estimate.riskPercent()).isNull();
    }

    @ParameterizedTest
    @CsvSource({"true,ACTIVE,0,DATE_INELIGIBLE", "true,ACTIVE,-1,DATE_INELIGIBLE",
            "false,ACTIVE,2,PRODUCT_INACTIVE", "true,BLOCKED,2,BLOCKED"})
    void excludedLotsRemainExplainableAndConsumeNoDemand(boolean active, String status, int days, String reason) {
        var forecast = new DemandForecast(TODAY, TODAY.minusDays(7), 14);
        var excluded = forecast.allocate(20, days, PRICE, active, status);
        assertThat(excluded.eligibility()).isEqualTo(reason);
        assertThat(excluded.reason()).isEqualTo(reason);
        assertThat(excluded.band()).isEqualTo("UNAVAILABLE");
        assertThat(excluded.retailExposure()).isNull();
        assertThat(forecast.allocate(20, 2, PRICE, true, "ACTIVE").expectedUnits()).isEqualByComparingTo("4");
    }
}
