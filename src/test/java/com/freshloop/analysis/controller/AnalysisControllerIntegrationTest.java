package com.freshloop.analysis.controller;

import com.freshloop.FreshLoopApplication;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnalysisControllerIntegrationTest {
    private static final String RUNS_URL = "/api/v1/analysis-runs";
    private static final String RISK_URL = "/api/v1/risk";
    private static final ZoneId STORE_ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);
    private static final LocalDate WINDOW_START = TODAY.minusDays(7);
    private static final Instant START_OF_TODAY = TODAY.atStartOfDay(STORE_ZONE).toInstant();
    private static final Instant INITIAL_TIME = START_OF_TODAY.plusSeconds(3_600);

    private static ConfigurableWebApplicationContext application;
    private static MockMvc httpClient;
    private static JdbcClient database;
    private static ObjectMapper objectMapper;
    private static MutableClock clock;

    private final List<UUID> fixtureStores = new ArrayList<>();
    private UUID storeId;
    private UUID productId;
    private UUID supplierId;

    @BeforeAll
    static void startApplication() {
        application = (ConfigurableWebApplicationContext) new SpringApplicationBuilder(
                FreshLoopApplication.class, ClockConfiguration.class)
                .run("--server.port=0", "--server.address=127.0.0.1");
        httpClient = MockMvcBuilders.webAppContextSetup(application).build();
        database = application.getBean(JdbcClient.class);
        objectMapper = application.getBean(ObjectMapper.class);
        clock = application.getBean(MutableClock.class);
    }

    @AfterAll
    static void closeApplication() {
        if (application != null) {
            application.close();
        }
    }

    @BeforeEach
    void createFixtures() {
        clock.setInstant(INITIAL_TIME);
        storeId = createStore("1900-01-01T00:00:00Z");
        productId = createProduct(storeId);
        supplierId = createSupplier(storeId);
    }

    @AfterEach
    void removeFixtures() {
        for (UUID fixtureStore : fixtureStores) {
            for (String table : List.of("alert_review_event", "alert", "risk_snapshot", "analysis_run", "audit_event", "idempotency_record",
                    "stock_movement", "waste_event", "sale_allocation", "sale",
                    "inventory_batch", "receipt", "product", "supplier", "app_user")) {
                database.sql("DELETE FROM " + table + " WHERE store_id = ?").param(fixtureStore).update();
            }
            database.sql("DELETE FROM store WHERE id = ?").param(fixtureStore).update();
        }
    }

    @Test
    void dailyAnalysisRunsOnceAtStoreLocalSixAndUsesScheduledTrigger() throws Exception {
        receive(productId, "SCHEDULED", 10, TODAY, TODAY.plusDays(2));
        var scheduler = application.getBean(com.freshloop.analysis.service.DailyAnalysisScheduler.class);
        clock.setInstant(TODAY.atTime(5, 59).atZone(STORE_ZONE).toInstant());
        scheduler.runScheduledAnalysisIfDue();
        assertThat(count("analysis_run")).isZero();

        clock.setInstant(TODAY.atTime(6, 0).atZone(STORE_ZONE).toInstant());
        scheduler.runScheduledAnalysisIfDue();
        scheduler.runScheduledAnalysisIfDue();
        assertThat(count("analysis_run")).isEqualTo(1);
        assertThat(database.sql("SELECT trigger_type FROM analysis_run WHERE store_id = ?")
                .param(storeId).query(String.class).single()).isEqualTo("SCHEDULED");
        assertThat(count("alert")).isEqualTo(1);
        assertThat(latest().path("freshness").asText()).isEqualTo("FRESH");
    }

    @Test
    void dashboardSeparatesCurrentOperationsFromUnavailableForecastExposure() throws Exception {
        UUID batch = receive(productId, "DASHBOARD", 10, TODAY, TODAY.plusDays(2));
        sell(2);
        waste(batch);
        completeRun();

        JsonNode dashboard = data(httpClient.perform(get("/api/v1/dashboard"))
                .andExpect(status().isOk()).andReturn());
        assertThat(dashboard.path("businessDate").asText()).isEqualTo(TODAY.toString());
        assertThat(dashboard.path("activeProducts").asLong()).isEqualTo(1);
        assertThat(dashboard.path("saleableBatches").asLong()).isEqualTo(1);
        assertThat(dashboard.path("nearExpiryBatches").asLong()).isEqualTo(1);
        assertDecimal(dashboard, "todaySalesValue", "60.00");
        assertDecimal(dashboard, "wasteCostValue", "22.00");
        assertThat(dashboard.path("unresolvedAlerts").asLong()).isEqualTo(1);
        assertThat(dashboard.path("retailExposure").isNull()).isTrue();
        assertThat(dashboard.path("exposureFreshness").asText()).isEqualTo("FRESH");
        assertThat(balance(batch)).isEqualTo(7);
        httpClient.perform(get("/api/v1/dashboard").param("from", TODAY.minusDays(367).toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void analysisDetectsAllFourConditionsAndClearsOnlyTheConditionThatEnded() throws Exception {
        setStoreDate(WINDOW_START);
        UUID surplus = receive(productId, "SURPLUS", 10, WINDOW_START, TODAY.plusDays(10));
        clock.setInstant(INITIAL_TIME);
        UUID nearExpiry = receive(productId, "NEAR", 10, TODAY, TODAY.plusDays(2));
        setStoreDate(TODAY.minusDays(1));
        UUID expired = receive(productId, "EXPIRED", 10, TODAY.minusDays(1), TODAY);
        clock.setInstant(INITIAL_TIME);
        UUID blocked = receive(productId, "BLOCKED-ALERT", 10, TODAY, TODAY.plusDays(10));
        httpClient.perform(patch("/api/v1/batches/{id}/status", blocked).contentType("application/json")
                .content("{\"status\":\"BLOCKED\",\"reason\":\"Inspection\",\"version\":0}"))
                .andExpect(status().isOk());
        completeRun();
        assertThat(alert(nearExpiry, "NEAR_EXPIRY").path("status").asText()).isEqualTo("OPEN");
        assertThat(alert(expired, "DATE_INELIGIBLE").path("status").asText()).isEqualTo("OPEN");
        assertThat(alert(blocked, "BLOCKED_STOCK").path("status").asText()).isEqualTo("OPEN");
        JsonNode surplusAlert = alert(surplus, "SURPLUS");
        assertThat(surplusAlert.path("status").asText()).isEqualTo("OPEN");

        updateProduct(productId, Map.of("active", false));
        clock.setInstant(INITIAL_TIME.plusSeconds(1));
        completeRun();
        JsonNode cleared = alert(surplus, "SURPLUS");
        assertThat(cleared.path("status").asText()).isEqualTo("RESOLVED");
        assertThat(cleared.path("conditionActive").asBoolean()).isFalse();
        assertThat(alertHistory(id(surplusAlert, "id")).path("items").get(0)
                .path("reasonCode").asText()).isEqualTo("CONDITION_CLEARED");
        assertThat(alert(nearExpiry, "NEAR_EXPIRY").path("conditionActive").asBoolean()).isTrue();
        assertThat(alert(blocked, "BLOCKED_STOCK").path("conditionActive").asBoolean()).isTrue();
    }

    @Test
    void alertEpisodeCanBeReviewedWithoutChangingStockAndReopensOnlyAfterConditionClears() throws Exception {
        UUID batchId = receive(productId, "ALERT-REVIEW", 10, TODAY, TODAY.plusDays(2));
        long originalRevision = revision();
        completeRun();
        JsonNode first = alert(batchId, "NEAR_EXPIRY");
        assertThat(first.path("episode").asInt()).isEqualTo(1);
        assertThat(first.path("status").asText()).isEqualTo("OPEN");
        assertThat(first.path("conditionActive").asBoolean()).isTrue();
        completeRun();
        assertThat(alerts("NEAR_EXPIRY", "OPEN").path("totalElements").asLong()).isEqualTo(1);

        JsonNode acknowledged = review(first, "ACKNOWLEDGED", null);
        assertThat(acknowledged.path("status").asText()).isEqualTo("ACKNOWLEDGED");
        JsonNode resolved = review(acknowledged, "RESOLVED", "Discounted for quick sale");
        assertThat(resolved.path("status").asText()).isEqualTo("RESOLVED");
        assertThat(resolved.path("version").asLong()).isEqualTo(2);
        assertThat(balance(batchId)).isEqualTo(10);
        assertThat(revision()).isEqualTo(originalRevision);
        assertThat(alertHistory(id(first, "id")).path("items").size()).isEqualTo(3);
        completeRun();
        assertThat(alert(batchId, "NEAR_EXPIRY").path("id").asText()).isEqualTo(first.path("id").asText());
        assertThat(alert(batchId, "NEAR_EXPIRY").path("status").asText()).isEqualTo("RESOLVED");

        database.sql("UPDATE inventory_batch SET available_quantity = 0 WHERE id = ?").param(batchId).update();
        completeRun();
        assertThat(alert(batchId, "NEAR_EXPIRY").path("conditionActive").asBoolean()).isFalse();
        database.sql("UPDATE inventory_batch SET available_quantity = 10 WHERE id = ?").param(batchId).update();
        clock.setInstant(INITIAL_TIME.plusSeconds(1));
        completeRun();
        JsonNode second = alert(batchId, "NEAR_EXPIRY");
        assertThat(second.path("id").asText()).isNotEqualTo(first.path("id").asText());
        assertThat(second.path("episode").asInt()).isEqualTo(2);
        assertThat(second.path("status").asText()).isEqualTo("OPEN");
    }

    @Test
    void alertReviewRejectsInvalidTransitionsAndStaleVersions() throws Exception {
        UUID batchId = receive(productId, "ALERT-CONFLICT", 10, TODAY, TODAY.plusDays(1));
        completeRun();
        JsonNode first = alert(batchId, "NEAR_EXPIRY");
        httpClient.perform(patch("/api/v1/alerts/{id}/review", id(first, "id"))
                .contentType("application/json").content("{\"status\":\"RESOLVED\",\"note\":\"  \",\"version\":0}"))
                .andExpect(status().isBadRequest());
        JsonNode acknowledged = review(first, "ACKNOWLEDGED", null);
        httpClient.perform(patch("/api/v1/alerts/{id}/review", id(first, "id"))
                .contentType("application/json").content("{\"status\":\"RESOLVED\",\"note\":\"Reviewed\",\"version\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        JsonNode resolved = review(acknowledged, "RESOLVED", "Reviewed");
        assertThat(review(resolved, "RESOLVED", "Reviewed")).isEqualTo(resolved);
        httpClient.perform(patch("/api/v1/alerts/{id}/review", id(first, "id"))
                .contentType("application/json").content("{\"status\":\"ACKNOWLEDGED\",\"version\":2}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    private JsonNode alerts(String type, String status) throws Exception {
        return data(httpClient.perform(get("/api/v1/alerts").param("type", type).param("status", status))
                .andExpect(status().isOk()).andReturn());
    }

    private JsonNode alert(UUID batchId, String type) throws Exception {
        return data(httpClient.perform(get("/api/v1/alerts").param("batchId", batchId.toString()).param("type", type))
                .andExpect(status().isOk()).andReturn()).path("items").get(0);
    }

    private JsonNode review(JsonNode alert, String statusValue, String note) throws Exception {
        var request = objectMapper.createObjectNode().put("status", statusValue).put("version", alert.path("version").asLong());
        if (note != null) request.put("note", note);
        return data(httpClient.perform(patch("/api/v1/alerts/{id}/review", id(alert, "id"))
                .contentType("application/json").content(request.toString()))
                .andExpect(status().isOk()).andReturn());
    }

    private JsonNode alertHistory(UUID alertId) throws Exception {
        return data(httpClient.perform(get("/api/v1/alerts/{id}/history", alertId))
                .andExpect(status().isOk()).andReturn());
    }

    @Test
    void riskRemainsEmptyUntilAnAnalysisGenerationHasCompleted() throws Exception {
        receive(productId, "WAITING", 10, TODAY, TODAY.plusDays(3));

        JsonNode metadata = latest();
        assertThat(metadata.path("businessDate").asText()).isEqualTo(TODAY.toString());
        assertThat(metadata.path("timezone").asText()).isEqualTo(STORE_ZONE.getId());
        assertThat(metadata.path("analysisState").asText()).isEqualTo("NOT_RUN");
        assertThat(metadata.path("freshness").asText()).isEqualTo("NOT_RUN");
        assertThat(metadata.path("lastSuccessfulRun").isNull()).isTrue();
        assertThat(metadata.path("lastAttempt").isNull()).isTrue();
        JsonNode page = risk(productId);
        assertThat(page.path("metadata")).isEqualTo(metadata);
        assertThat(page.path("items").size()).isZero();
        assertThat(page.path("totalElements").asLong()).isZero();
        assertThat(count("analysis_run")).isZero();
    }

    @Test
    void completeGenerationUsesOnlyCompletedStoreDaysAndSurvivesApplicationRestart() throws Exception {
        LocalDate firstReceipt = WINDOW_START.minusDays(1);
        setStoreDate(firstReceipt);
        receive(productId, "SOLD-THROUGH", 85, firstReceipt, TODAY);
        sell(1);
        clock.setInstant(WINDOW_START.atStartOfDay(STORE_ZONE).toInstant());
        sell(42);
        clock.setInstant(START_OF_TODAY.minusSeconds(1));
        sell(42);

        clock.setInstant(INITIAL_TIME);
        UUID batchId = receive(productId, "CURRENT", 103, TODAY, TODAY.plusDays(5));
        sell(2);
        waste(batchId);
        long revision = revision();
        long movementCount = count("stock_movement");
        long saleCount = count("sale");
        long wasteCount = count("waste_event");

        JsonNode run = completeRun();
        UUID runId = id(run, "runId");
        assertThat(run.path("businessDate").asText()).isEqualTo(TODAY.toString());
        assertThat(run.path("windowStart").asText()).isEqualTo(WINDOW_START.toString());
        assertThat(run.path("windowEndExclusive").asText()).isEqualTo(TODAY.toString());
        assertThat(run.path("startedAt").asText()).isEqualTo(INITIAL_TIME.toString());
        assertThat(run.path("completedAt").asText()).isEqualTo(INITIAL_TIME.toString());
        assertThat(run.path("policyVersion").asText()).isNotBlank();
        assertThat(run.path("inputRevision").asLong()).isEqualTo(revision);
        assertThat(run.path("batchCount").asInt()).isEqualTo(1);
        assertThat(run.path("errorCode").isNull()).isTrue();

        JsonNode page = risk(productId);
        JsonNode row = row(page, batchId);
        assertThat(row.path("observationStartDate").asText()).isEqualTo(firstReceipt.toString());
        assertThat(row.path("quantity").asLong()).isEqualTo(100);
        assertThat(row.path("daysRemaining").asInt()).isEqualTo(5);
        assertThat(row.path("observedDays").asInt()).isEqualTo(7);
        assertThat(row.path("salesUnits").asLong()).isEqualTo(84);
        assertThat(row.path("confidence").asText()).isEqualTo("BASELINE");
        assertThat(row.path("eligibility").asText()).isEqualTo("ELIGIBLE");
        assertThat(row.path("band").asText()).isEqualTo("MEDIUM");
        assertDecimal(row, "averageDailyDemand", "12");
        assertDecimal(row, "expectedUnits", "60");
        assertDecimal(row, "surplusUnits", "40");
        assertDecimal(row, "riskPercent", "40");
        assertDecimal(row, "retailExposure", "1200.00");
        assertThat(latest().path("lastSuccessfulRun")).isEqualTo(run);
        assertThat(latest().path("freshness").asText()).isEqualTo("FRESH");
        assertThat(count("analysis_run")).isEqualTo(1);
        assertThat(count("risk_snapshot")).isEqualTo(1);
        assertThat(database.sql("SELECT action FROM audit_event WHERE entity_id = ?")
                .param(runId).query(String.class).single()).isEqualTo("RUN_ANALYSIS");
        assertThat(balance(batchId)).isEqualTo(100);
        assertThat(revision()).isEqualTo(revision);
        assertThat(count("stock_movement")).isEqualTo(movementCount);
        assertThat(count("sale")).isEqualTo(saleCount);
        assertThat(count("waste_event")).isEqualTo(wasteCount);

        closeApplication();
        startApplication();
        assertThat(risk(productId)).isEqualTo(page);
    }

    @Test
    void eligibleBatchesShareCumulativeDemandAndUnavailableBatchesStayVisible() throws Exception {
        setStoreDate(WINDOW_START);
        receive(productId, "HISTORIC", 84, WINDOW_START, TODAY);
        sell(84);
        setStoreDate(TODAY.minusDays(1));
        UUID expired = receive(productId, "EXPIRING", 50, TODAY.minusDays(1), TODAY);
        clock.setInstant(INITIAL_TIME);
        UUID blocked = receive(productId, "BLOCKED", 50, TODAY, TODAY.plusDays(1));
        httpClient.perform(patch("/api/v1/batches/{id}/status", blocked).contentType("application/json")
                        .content("""
                                {"status":"BLOCKED","reason":"Inspection","version":0}
                                """))
                .andExpect(status().isOk());
        UUID early = receive(productId, "EARLY", 40, TODAY, TODAY.plusDays(2));
        UUID late = receive(productId, "LATE", 60, TODAY, TODAY.plusDays(5));
        UUID inactiveProduct = createProduct(storeId);
        UUID inactive = receive(inactiveProduct, "INACTIVE", 30, WINDOW_START, TODAY.plusDays(3));
        updateProduct(inactiveProduct, Map.of("active", false));

        completeRun();
        JsonNode page = risk(productId);
        assertThat(page.path("totalElements").asLong()).isEqualTo(4);
        JsonNode earlyRisk = row(page, early);
        JsonNode lateRisk = row(page, late);
        assertDecimal(earlyRisk, "priorExpectedUnits", "0");
        assertDecimal(earlyRisk, "expectedUnits", "24");
        assertDecimal(earlyRisk, "surplusUnits", "16");
        assertDecimal(lateRisk, "priorExpectedUnits", "24");
        assertDecimal(lateRisk, "expectedUnits", "36");
        assertDecimal(lateRisk, "surplusUnits", "24");
        assertUnavailable(row(page, expired), "DATE_INELIGIBLE", 50);
        assertUnavailable(row(page, blocked), "BLOCKED", 50);
        assertUnavailable(row(risk(inactiveProduct), inactive), "PRODUCT_INACTIVE", 30);
    }

    @Test
    void partialZeroSaleAndMissingHistoryProduceDifferentResults() throws Exception {
        LocalDate partialStart = TODAY.minusDays(2);
        setStoreDate(partialStart);
        UUID partial = receive(productId, "PARTIAL", 10, partialStart, TODAY.plusDays(3));
        sell(3);
        clock.setInstant(INITIAL_TIME);
        UUID zeroProduct = createProduct(storeId);
        UUID zero = receive(zeroProduct, "OBSERVED-NO-SALES", 10, WINDOW_START, TODAY.plusDays(3));
        UUID newProduct = createProduct(storeId);
        UUID receivedToday = receive(newProduct, "NEW", 10, TODAY, TODAY.plusDays(3));

        completeRun();
        JsonNode partialRisk = row(risk(productId), partial);
        assertThat(partialRisk.path("observedDays").asInt()).isEqualTo(2);
        assertThat(partialRisk.path("confidence").asText()).isEqualTo("LOW");
        assertDecimal(partialRisk, "averageDailyDemand", "1.5");
        assertDecimal(partialRisk, "expectedUnits", "4.5");
        assertDecimal(partialRisk, "surplusUnits", "2.5");

        JsonNode zeroRisk = row(risk(zeroProduct), zero);
        assertThat(zeroRisk.path("observedDays").asInt()).isEqualTo(7);
        assertThat(zeroRisk.path("reason").asText()).isEqualTo("ZERO_RECENT_SALES");
        assertThat(zeroRisk.path("band").asText()).isEqualTo("CRITICAL");
        assertDecimal(zeroRisk, "expectedUnits", "0");
        assertDecimal(zeroRisk, "surplusUnits", "10");

        JsonNode newRisk = row(risk(newProduct), receivedToday);
        assertThat(newRisk.path("observedDays").asInt()).isZero();
        assertThat(newRisk.path("confidence").asText()).isEqualTo("INSUFFICIENT_HISTORY");
        assertThat(newRisk.path("reason").asText()).isEqualTo("INSUFFICIENT_HISTORY");
        assertThat(newRisk.path("band").asText()).isEqualTo("UNAVAILABLE");
        assertThat(newRisk.path("averageDailyDemand").isNull()).isTrue();
        assertThat(newRisk.path("expectedUnits").isNull()).isTrue();
        assertThat(newRisk.path("surplusUnits").isNull()).isTrue();
    }

    @Test
    void priceAndStockChangesLeavePastSnapshotsIntactUntilRefreshed() throws Exception {
        UUID batchId = receive(productId, "REVISION", 10, WINDOW_START, TODAY.plusDays(5));
        JsonNode firstRun = completeRun();
        JsonNode initial = row(risk(productId), batchId);

        updateProduct(productId, Map.of("sellingPrice", "35.00"));
        assertThat(latest().path("freshness").asText()).isEqualTo("STALE");
        assertThat(row(risk(productId), batchId)).isEqualTo(initial);
        completeRun();
        JsonNode repriced = row(risk(productId), batchId);
        assertDecimal(repriced, "sellingPrice", "35.00");
        assertDecimal(repriced, "retailExposure", "350.00");

        sell(1);
        assertThat(latest().path("freshness").asText()).isEqualTo("STALE");
        assertThat(row(risk(productId), batchId)).isEqualTo(repriced);
        JsonNode refreshed = completeRun();
        assertThat(refreshed.path("inputRevision").asLong()).isEqualTo(revision());
        assertThat(row(risk(productId), batchId).path("quantity").asLong()).isEqualTo(9);
        assertThat(database.sql("SELECT quantity FROM risk_snapshot WHERE run_id = ? AND batch_id = ?")
                .params(id(firstRun, "runId"), batchId).query(Long.class).single()).isEqualTo(10);
    }

    @Test
    void storeMidnightMakesAnUnchangedRevisionStale() throws Exception {
        UUID batchId = receive(productId, "MIDNIGHT", 10, WINDOW_START, TODAY.plusDays(1));
        Instant nextMidnight = TODAY.plusDays(1).atStartOfDay(STORE_ZONE).toInstant();
        clock.setInstant(nextMidnight.minusSeconds(1));
        JsonNode run = completeRun();

        assertThat(latest().path("freshness").asText()).isEqualTo("FRESH");
        assertThat(row(risk(productId), batchId).path("daysRemaining").asInt()).isEqualTo(1);
        clock.setInstant(nextMidnight);
        JsonNode afterMidnight = latest();
        assertThat(afterMidnight.path("businessDate").asText()).isEqualTo(TODAY.plusDays(1).toString());
        assertThat(afterMidnight.path("freshness").asText()).isEqualTo("STALE");
        assertThat(afterMidnight.path("lastSuccessfulRun")).isEqualTo(run);
        assertThat(revision()).isEqualTo(run.path("inputRevision").asLong());
        assertThat(row(risk(productId), batchId).path("daysRemaining").asInt()).isEqualTo(1);

        completeRun();
        assertUnavailable(row(risk(productId), batchId), "DATE_INELIGIBLE", 10);
    }

    @Test
    void failedAuditRollsBackTheGenerationAndPreservesLastCompleteSnapshots() throws Exception {
        UUID batchId = receive(productId, "PUBLISHED", 10, WINDOW_START, TODAY.plusDays(5));
        JsonNode previous = completeRun();
        JsonNode previousRow = row(risk(productId), batchId);
        receive(productId, "NEW-SNAPSHOT", 10, TODAY, TODAY.plusDays(5));
        long auditCount = count("audit_event");
        long alertCount = count("alert");
        long reviewEventCount = count("alert_review_event");

        String trigger = "reject_risk_audit_" + UUID.randomUUID().toString().replace("-", "");
        database.sql("""
                CREATE FUNCTION %s() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF NEW.store_id = '%s' AND NEW.action = 'RUN_ANALYSIS' THEN
                        RAISE EXCEPTION 'intentional analysis audit failure';
                    END IF;
                    RETURN NEW;
                END $$
                """.formatted(trigger, storeId)).update();
        try {
            database.sql("CREATE TRIGGER %s BEFORE INSERT ON audit_event FOR EACH ROW EXECUTE FUNCTION %s()"
                    .formatted(trigger, trigger)).update();
            try {
                run("{}").andExpect(status().isInternalServerError())
                        .andExpect(jsonPath("$.code").value("ANALYSIS_FAILED"));
            } finally {
                database.sql("DROP TRIGGER " + trigger + " ON audit_event").update();
            }
        } finally {
            database.sql("DROP FUNCTION " + trigger + "()").update();
        }

        JsonNode metadata = latest();
        JsonNode failure = metadata.path("lastAttempt");
        assertThat(metadata.path("analysisState").asText()).isEqualTo("FAILED");
        assertThat(metadata.path("freshness").asText()).isEqualTo("STALE");
        assertThat(metadata.path("lastSuccessfulRun")).isEqualTo(previous);
        assertThat(failure.path("status").asText()).isEqualTo("FAILED");
        assertThat(failure.path("errorCode").asText()).isEqualTo("ANALYSIS_FAILED");
        assertThat(id(failure, "runId")).isNotEqualTo(id(previous, "runId"));
        assertThat(count("analysis_run")).isEqualTo(2);
        assertThat(count("risk_snapshot")).isEqualTo(1);
        assertThat(count("alert")).isEqualTo(alertCount);
        assertThat(count("alert_review_event")).isEqualTo(reviewEventCount);
        assertThat(count("audit_event")).isEqualTo(auditCount);
        assertThat(row(risk(productId), batchId)).isEqualTo(previousRow);

        completeRun();
        assertThat(latest().path("analysisState").asText()).isEqualTo("COMPLETE");
        assertThat(latest().path("freshness").asText()).isEqualTo("FRESH");
        assertThat(risk(productId).path("totalElements").asLong()).isEqualTo(2);
    }

    @Test
    void riskFiltersAndPaginatesOneStoreAndDoesNotExposeAnotherStoresGeneration() throws Exception {
        UUID critical = receive(productId, "CRITICAL", 10, WINDOW_START, TODAY.plusDays(5));
        UUID exhaustedSoon = receive(productId, "SOON", 10, TODAY, TODAY.plusDays(1));
        UUID otherProduct = createProduct(storeId);
        receive(otherProduct, "OTHER-PRODUCT", 5, WINDOW_START, TODAY.plusDays(2));
        JsonNode original = completeRun();

        for (int page = 0; page <= 1; page++) {
            httpClient.perform(get(RISK_URL).param("productId", productId.toString()).param("band", "CRITICAL")
                            .param("size", "1").param("page", Integer.toString(page)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.page").value(page))
                    .andExpect(jsonPath("$.data.size").value(1))
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.totalPages").value(2))
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].batchId")
                            .value((page == 0 ? exhaustedSoon : critical).toString()));
        }
        httpClient.perform(get(RISK_URL).param("productId", productId.toString()).param("band", "NONE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(0));

        UUID selectedStore = createStore("1899-01-01T00:00:00Z");
        supplierId = createSupplier(selectedStore);
        UUID selectedProduct = createProduct(selectedStore);
        UUID selectedBatch = receive(selectedProduct, "SELECTED-STORE", 5, WINDOW_START, TODAY.plusDays(2));
        assertThat(latest().path("analysisState").asText()).isEqualTo("NOT_RUN");
        JsonNode selectedRun = completeRun();
        assertThat(id(selectedRun, "runId")).isNotEqualTo(id(original, "runId"));
        JsonNode selectedPage = data(httpClient.perform(get(RISK_URL)).andExpect(status().isOk()).andReturn());
        assertThat(selectedPage.path("totalElements").asLong()).isEqualTo(1);
        assertThat(row(selectedPage, selectedBatch).path("productId").asText()).isEqualTo(selectedProduct.toString());
        assertThat(risk(productId).path("totalElements").asLong()).isZero();
    }

    @Test
    void invalidRunAndFilterRequestsDoNotCreateGenerations() throws Exception {
        for (String invalidBody : List.of("{\"force\":true}", "[]", "{broken")) {
            run(invalidBody).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        for (Map.Entry<String, String> filter : Map.of(
                "productId", "not-a-uuid", "band", "EXTREME", "page", "-1", "size", "101").entrySet()) {
            httpClient.perform(get(RISK_URL).param(filter.getKey(), filter.getValue()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        assertThat(count("analysis_run")).isZero();
    }

    @Test
    void secondManualRunConflictsWithoutWaitingForTheFirstRunToFinish() throws Exception {
        receive(productId, "CONCURRENT", 10, WINDOW_START, TODAY.plusDays(3));
        try (var executor = Executors.newFixedThreadPool(2);
                var connection = application.getBean(DataSource.class).getConnection()) {
            connection.setAutoCommit(false);
            int blockerPid;
            try (var statement = connection.prepareStatement("SELECT pg_backend_pid() FROM store WHERE id = ? FOR UPDATE")) {
                statement.setObject(1, storeId);
                try (var result = statement.executeQuery()) {
                    assertThat(result.next()).isTrue();
                    blockerPid = result.getInt(1);
                }
            }

            var first = executor.submit(() -> run("{}").andExpect(status().isCreated()).andReturn());
            try {
                awaitStoreLockWait(blockerPid);
                var second = executor.submit(() -> run("{}").andExpect(status().isConflict())
                        .andExpect(jsonPath("$.code").value("ANALYSIS_RUNNING")).andReturn());
                second.get(3, TimeUnit.SECONDS);
                assertThat(first.isDone()).isFalse();
            } finally {
                connection.rollback();
            }
            first.get(10, TimeUnit.SECONDS);
        }
        assertThat(count("analysis_run")).isEqualTo(1);
        assertThat(count("risk_snapshot")).isEqualTo(1);
    }

    private void awaitStoreLockWait(int blockerPid) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            boolean waiting = database.sql("""
                    SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE ? = ANY(pg_blocking_pids(pid)))
                    """).param(blockerPid).query(Boolean.class).single();
            if (waiting) {
                return;
            }
            Thread.sleep(25);
        }
        throw new AssertionError("The first analysis did not wait for the store lock");
    }

    private UUID createStore(String createdAt) {
        UUID id = database.sql("""
                INSERT INTO store (name, timezone, currency, created_at)
                VALUES ('Risk test store', 'Asia/Kolkata', 'INR', CAST(? AS timestamptz)) RETURNING id
                """).param(createdAt).query(UUID.class).single();
        fixtureStores.add(id);
        database.sql("""
                INSERT INTO app_user (store_id, username, password_hash, role, active)
                VALUES (?, ?, '!disabled!', 'ADMIN', false)
                """).params(id, "local-development-" + id).update();
        return id;
    }

    private UUID createProduct(UUID productStore) {
        return database.sql("""
                INSERT INTO product (store_id, sku, name, unit, selling_price)
                VALUES (?, ?, 'Risk milk', 'packet', 30) RETURNING id
                """).params(productStore, UUID.randomUUID().toString().toUpperCase(Locale.ROOT))
                .query(UUID.class).single();
    }

    private UUID createSupplier(UUID supplierStore) {
        return database.sql("INSERT INTO supplier (store_id, name) VALUES (?, 'Risk dairy') RETURNING id")
                .param(supplierStore).query(UUID.class).single();
    }

    private UUID receive(UUID product, String code, long quantity, LocalDate receivedOn, LocalDate expiresOn)
            throws Exception {
        MvcResult receipt = httpClient.perform(post("/api/v1/receipts")
                        .header("Idempotency-Key", UUID.randomUUID().toString()).contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "productId", product, "supplierId", supplierId, "batchCode", code,
                                "quantity", quantity, "unitCost", "22.00", "receivedOn", receivedOn,
                                "expiresOn", expiresOn))))
                .andExpect(status().isCreated()).andReturn();
        return id(data(receipt), "batchId");
    }

    private void sell(long quantity) throws Exception {
        httpClient.perform(post("/api/v1/sales").header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(objectMapper.writeValueAsString(
                                Map.of("productId", productId, "quantity", quantity))))
                .andExpect(status().isCreated());
    }

    private void waste(UUID batchId) throws Exception {
        httpClient.perform(post("/api/v1/waste").header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(objectMapper.writeValueAsString(
                                Map.of("batchId", batchId, "quantity", 1, "reason", "DAMAGED"))))
                .andExpect(status().isCreated());
    }

    private void updateProduct(UUID product, Map<String, Object> changes) throws Exception {
        long version = database.sql("SELECT version FROM product WHERE id = ?").param(product).query(Long.class).single();
        var payload = objectMapper.valueToTree(changes);
        var request = objectMapper.createObjectNode();
        request.setAll((tools.jackson.databind.node.ObjectNode) payload);
        request.put("version", version);
        httpClient.perform(patch("/api/v1/products/{id}", product).contentType("application/json").content(request.toString()))
                .andExpect(status().isOk());
    }

    private ResultActions run(String payload) throws Exception {
        return httpClient.perform(post(RUNS_URL).contentType("application/json").content(payload));
    }

    private JsonNode completeRun() throws Exception {
        return data(run("{}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("COMPLETE")).andReturn());
    }

    private JsonNode latest() throws Exception {
        return data(httpClient.perform(get(RUNS_URL + "/latest")).andExpect(status().isOk()).andReturn());
    }

    private JsonNode risk(UUID product) throws Exception {
        return data(httpClient.perform(get(RISK_URL).param("productId", product.toString()))
                .andExpect(status().isOk()).andReturn());
    }

    private static JsonNode row(JsonNode page, UUID batchId) {
        for (JsonNode item : page.path("items")) {
            if (batchId.equals(id(item, "batchId"))) {
                return item;
            }
        }
        throw new AssertionError("No risk snapshot for batch " + batchId + " in " + page);
    }

    private static void assertDecimal(JsonNode row, String property, String expected) {
        assertThat(new java.math.BigDecimal(row.path(property).asText())).as(property).isEqualByComparingTo(expected);
    }

    private static void assertUnavailable(JsonNode row, String reason, long quantity) {
        assertThat(row.path("eligibility").asText()).isEqualTo(reason);
        assertThat(row.path("reason").asText()).isEqualTo(reason);
        assertThat(row.path("band").asText()).isEqualTo("UNAVAILABLE");
        assertThat(row.path("quantity").asLong()).isEqualTo(quantity);
        assertThat(row.path("expectedUnits").isNull()).isTrue();
        assertThat(row.path("surplusUnits").isNull()).isTrue();
        assertThat(row.path("retailExposure").isNull()).isTrue();
    }

    private static JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private static UUID id(JsonNode node, String field) {
        return UUID.fromString(node.path(field).asText());
    }

    private long count(String table) {
        return database.sql("SELECT count(*) FROM " + table + " WHERE store_id = ?")
                .param(storeId).query(Long.class).single();
    }

    private long revision() {
        return database.sql("SELECT inventory_revision FROM store WHERE id = ?").param(storeId).query(Long.class).single();
    }

    private long balance(UUID batchId) {
        return database.sql("SELECT available_quantity FROM inventory_batch WHERE id = ?")
                .param(batchId).query(Long.class).single();
    }

    private static void setStoreDate(LocalDate date) {
        clock.setInstant(date.atTime(LocalTime.NOON).atZone(STORE_ZONE).toInstant());
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock analysisTestClock() {
            return new MutableClock(new AtomicReference<>(INITIAL_TIME), ZoneOffset.UTC);
        }
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> currentInstant;
        private final ZoneId zone;

        MutableClock(AtomicReference<Instant> currentInstant, ZoneId zone) {
            this.currentInstant = currentInstant;
            this.zone = zone;
        }

        void setInstant(Instant instant) {
            currentInstant.set(instant);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zoneId) {
            return new MutableClock(currentInstant, zoneId);
        }

        @Override
        public Instant instant() {
            return currentInstant.get();
        }
    }
}
