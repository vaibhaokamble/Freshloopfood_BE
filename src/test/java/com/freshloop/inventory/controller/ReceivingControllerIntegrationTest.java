package com.freshloop.inventory.controller;

import com.freshloop.FreshLoopApplication;
import com.freshloop.inventory.request.CreateReceiptRequest;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ReceivingControllerIntegrationTest {
    private static ConfigurableWebApplicationContext application;
    private static MockMvc httpClient;
    private static JdbcClient database;
    private static ObjectMapper objectMapper;
    private static MutableClock testClock;
    private UUID productId;
    private UUID supplierId;
    private UUID storeId;
    private final LocalDate today = LocalDate.of(2026, 12, 5);

    static class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;
        private final ZoneId zone;
        MutableClock() {
            this(new AtomicReference<>(Instant.parse("2026-12-04T19:30:00Z")), ZoneOffset.UTC);
        }
        private MutableClock(AtomicReference<Instant> instant, ZoneId zone) {
            this.instant = instant;
            this.zone = zone;
        }
        void setInstant(Instant value) { instant.set(value); }
        @Override public ZoneId getZone() { return zone; }
        @Override public Clock withZone(ZoneId zoneId) { return new MutableClock(instant, zoneId); }
        @Override public Instant instant() { return instant.get(); }
    }

    @TestConfiguration
    static class TestClockConfiguration {
        @Bean @Primary
        MutableClock testClock() { return new MutableClock(); }
    }

    @BeforeAll
    static void startApplication() {
        application = (ConfigurableWebApplicationContext) new SpringApplicationBuilder(
                FreshLoopApplication.class, TestClockConfiguration.class)
                .run("--server.port=0", "--server.address=127.0.0.1");
        httpClient = MockMvcBuilders.webAppContextSetup(application).build();
        database = application.getBean(JdbcClient.class);
        objectMapper = application.getBean(ObjectMapper.class);
        testClock = application.getBean(MutableClock.class);
    }

    @AfterAll
    static void closeApplication() { if (application != null) application.close(); }

    @BeforeEach
    void createCatalogFixtures() {
        testClock.setInstant(Instant.parse("2026-12-04T19:30:00Z"));
        storeId = database.sql("SELECT id FROM store ORDER BY created_at, id LIMIT 1").query(UUID.class).single();
        productId = database.sql("""
                INSERT INTO product (store_id, sku, name, unit, selling_price)
                VALUES (?, ?, 'Receiving test milk', 'packet', 30) RETURNING id
                """).params(storeId, UUID.randomUUID().toString().toUpperCase()).query(UUID.class).single();
        supplierId = database.sql("INSERT INTO supplier (store_id, name) VALUES (?, 'Receiving supplier') RETURNING id")
                .param(storeId).query(UUID.class).single();
    }

    @AfterEach
    void removeFixtures() {
        database.sql("DELETE FROM idempotency_record WHERE resource_id IN (SELECT id FROM receipt WHERE product_id = ?)")
                .param(productId).update();
        database.sql("DELETE FROM audit_event WHERE entity_id IN (SELECT id FROM receipt WHERE product_id = ?)")
                .param(productId).update();
        database.sql("DELETE FROM stock_movement WHERE receipt_id IN (SELECT id FROM receipt WHERE product_id = ?)")
                .param(productId).update();
        database.sql("DELETE FROM inventory_batch WHERE product_id = ?").param(productId).update();
        database.sql("DELETE FROM receipt WHERE product_id = ?").param(productId).update();
        database.sql("DELETE FROM product WHERE id = ?").param(productId).update();
        database.sql("DELETE FROM supplier WHERE id = ?").param(supplierId).update();
    }

    private CreateReceiptRequest request(String batchCode, long quantity, LocalDate expiry) {
        return new CreateReceiptRequest(productId, supplierId, batchCode, quantity, "22.00", today, expiry);
    }

    private MvcResult receive(String key, CreateReceiptRequest receiptRequest) throws Exception {
        return httpClient.perform(post("/api/v1/receipts").header("Idempotency-Key", key)
                .contentType("application/json").content(objectMapper.writeValueAsString(receiptRequest))).andReturn();
    }

    private long receiptCount() {
        return database.sql("SELECT count(*) FROM receipt WHERE product_id = ?").param(productId).query(Long.class).single();
    }

    @Test
    void actualHttpRequestsReturnCreatedAndReplayHeaders() throws Exception {
        int port = Integer.parseInt(application.getEnvironment().getProperty("local.server.port"));
        String key = UUID.randomUUID().toString();
        var httpRequest = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/receipts"))
                .header("Content-Type", "application/json").header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(
                        request("REAL-HTTP", 40, today.plusDays(2))))).build();
        try (var networkClient = HttpClient.newHttpClient()) {
            var originalResponse = networkClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            var replayResponse = networkClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            assertThat(originalResponse.statusCode()).isEqualTo(201);
            assertThat(originalResponse.headers().firstValue("Location").orElseThrow()).contains("/api/v1/receipts/");
            assertThat(replayResponse.statusCode()).isEqualTo(201);
            assertThat(replayResponse.headers().firstValue("Idempotency-Replayed").orElseThrow()).isEqualTo("true");
            assertThat(replayResponse.body()).isEqualTo(originalResponse.body());
        }
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test
    void twoBatchesSurviveRestartAndReconcileWithLedger() throws Exception {
        long previousRevision = database.sql("SELECT inventory_revision FROM store WHERE id = ?")
                .param(storeId).query(Long.class).single();
        var firstReceipt = receive(UUID.randomUUID().toString(), request("MILK-A", 40, today.plusDays(2)));
        assertThat(firstReceipt.getResponse().getStatus()).isEqualTo(201);
        var data = objectMapper.readTree(firstReceipt.getResponse().getContentAsString()).get("data");
        String receiptId = data.get("receiptId").asText();
        String batchId = data.get("batchId").asText();
        assertThat(receive(UUID.randomUUID().toString(), request("MILK-B", 60, today.plusDays(5)))
                .getResponse().getStatus()).isEqualTo(201);
        application.close();
        startApplication();
        httpClient.perform(get("/api/v1/batches").param("productId", productId.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.items[0].batchCode").value("MILK-A"))
                .andExpect(jsonPath("$.data.items[0].availableQuantity").value(40))
                .andExpect(jsonPath("$.data.items[0].eligibility").value("ELIGIBLE"));
        httpClient.perform(get("/api/v1/receipts/" + receiptId))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.batchId").value(batchId));
        httpClient.perform(get("/api/v1/batches/" + batchId + "/movements"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].delta").value(40));
        assertThat(receiptCount()).isEqualTo(2);
        assertThat(database.sql("""
                SELECT count(*) FROM inventory_batch batch WHERE product_id = ? AND available_quantity <>
                    (SELECT coalesce(sum(delta), 0) FROM stock_movement WHERE batch_id = batch.id)
                """).param(productId).query(Long.class).single()).isZero();
        assertThat(database.sql("SELECT inventory_revision FROM store WHERE id = ?")
                .param(storeId).query(Long.class).single()).isEqualTo(previousRevision + 2);
        assertThat(database.sql("SELECT observation_start_date FROM product WHERE id = ?")
                .param(productId).query(LocalDate.class).single()).isEqualTo(today);
        assertThat(database.sql("""
                SELECT count(*) FROM audit_event
                WHERE entity_id IN (SELECT id FROM receipt WHERE product_id = ?)
                  AND after_json->>'batchId' IS NOT NULL
                """).param(productId).query(Long.class).single()).isEqualTo(2);
    }

    @Test
    void retriesReplayTheOriginalResponseEvenAfterExpiry() throws Exception {
        String key = UUID.randomUUID().toString();
        var receiptRequest = request("RETRY-A", 40, today.plusDays(1));
        var original = receive(key, receiptRequest);
        var replay = receive(key, receiptRequest);
        assertThat(replay.getResponse().getStatus()).isEqualTo(201);
        assertThat(replay.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("true");
        assertThat(replay.getResponse().getContentAsString()).isEqualTo(original.getResponse().getContentAsString());
        assertThat(receive(key, request("RETRY-A", 41, today.plusDays(1))).getResponse().getStatus()).isEqualTo(409);
        testClock.setInstant(Instant.parse("2026-12-10T19:30:00Z"));
        database.sql("UPDATE supplier SET active = false WHERE id = ?").param(supplierId).update();
        assertThat(receive(key, receiptRequest).getResponse().getContentAsString())
                .isEqualTo(original.getResponse().getContentAsString());
        String batchId = objectMapper.readTree(original.getResponse().getContentAsString()).get("data").get("batchId").asText();
        httpClient.perform(get("/api/v1/batches/" + batchId))
                .andExpect(jsonPath("$.data.eligibility").value("DATE_INELIGIBLE"));
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test
    void invalidInputsAndDuplicateBatchesLeaveNoPartialWrites() throws Exception {
        var valid = request("VALID-A", 20, today.plusDays(2));
        httpClient.perform(get("/api/v1/receipts/context"))
                .andExpect(jsonPath("$.data.businessDate").value("2026-12-05"));
        httpClient.perform(post("/api/v1/receipts").contentType("application/json")
                .content(objectMapper.writeValueAsString(valid))).andExpect(status().isBadRequest());
        for (var invalid : List.of(request("EXPIRED", 20, today), request("ZERO", 0, today.plusDays(2)),
                request("TOO-MANY", 1000001, today.plusDays(2)),
                new CreateReceiptRequest(productId, supplierId, "FUTURE", 20L, "0.00",
                        today.plusDays(1), today.plusDays(2)),
                new CreateReceiptRequest(productId, supplierId, "BAD-COST", 20L, "-1", today, today.plusDays(2)))) {
            assertThat(receive(UUID.randomUUID().toString(), invalid).getResponse().getStatus()).isEqualTo(400);
        }
        String validJson = objectMapper.writeValueAsString(valid);
        for (String invalidJson : List.of(validJson.replace("\"quantity\":20", "\"quantity\":20.5"),
                validJson.replace("\"quantity\":20", "\"quantity\":\"20\""),
                validJson.replace("}", ",\"storeId\":\"" + storeId + "\"}"))) {
            httpClient.perform(post("/api/v1/receipts").header("Idempotency-Key", UUID.randomUUID())
                    .contentType("application/json").content(invalidJson)).andExpect(status().isBadRequest());
        }
        assertThat(receiptCount()).isZero();
        database.sql("UPDATE product SET active = false WHERE id = ?").param(productId).update();
        assertThat(receive(UUID.randomUUID().toString(), valid).getResponse().getStatus()).isEqualTo(409);
        database.sql("UPDATE product SET active = true WHERE id = ?").param(productId).update();
        database.sql("UPDATE supplier SET active = false WHERE id = ?").param(supplierId).update();
        assertThat(receive(UUID.randomUUID().toString(), valid).getResponse().getStatus()).isEqualTo(409);
        database.sql("UPDATE supplier SET active = true WHERE id = ?").param(supplierId).update();
        assertThat(receive(UUID.randomUUID().toString(), valid).getResponse().getStatus()).isEqualTo(201);
        assertThat(receive(UUID.randomUUID().toString(), valid).getResponse().getStatus()).isEqualTo(409);
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test
    void simultaneousRetriesCreateOneReceipt() throws Exception {
        var receiptRequest = request("CONCURRENT", 40, today.plusDays(2));
        String key = UUID.randomUUID().toString();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> { start.await(); return receive(key, receiptRequest); });
            var second = executor.submit(() -> { start.await(); return receive(key, receiptRequest); });
            start.countDown();
            var firstResponse = first.get(30, TimeUnit.SECONDS).getResponse();
            var secondResponse = second.get(30, TimeUnit.SECONDS).getResponse();
            assertThat(firstResponse.getStatus()).isEqualTo(201);
            assertThat(secondResponse.getStatus()).isEqualTo(201);
            assertThat(firstResponse.getContentAsString()).isEqualTo(secondResponse.getContentAsString());
            assertThat(List.of(firstResponse.getHeader("Idempotency-Replayed"),
                    secondResponse.getHeader("Idempotency-Replayed"))).containsExactlyInAnyOrder("true", "false");
        }
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test
    void differentRequestsCannotCreateTheSameBatchTwice() throws Exception {
        var start = new CountDownLatch(1);
        var receiptRequest = request("CONCURRENT-DUPLICATE", 40, today.plusDays(2));
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> { start.await(); return receive(UUID.randomUUID().toString(), receiptRequest); });
            var second = executor.submit(() -> { start.await(); return receive(UUID.randomUUID().toString(), receiptRequest); });
            start.countDown();
            assertThat(List.of(first.get(30, TimeUnit.SECONDS).getResponse().getStatus(),
                    second.get(30, TimeUnit.SECONDS).getResponse().getStatus())).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test
    void aFailedLedgerInsertRollsBackEverythingAndCanBeRetried() throws Exception {
        String functionName = "reject_movement_" + UUID.randomUUID().toString().replace("-", "");
        long previousRevision = database.sql("SELECT inventory_revision FROM store WHERE id = ?")
                .param(storeId).query(Long.class).single();
        database.sql("CREATE FUNCTION " + functionName + "() RETURNS trigger LANGUAGE plpgsql AS $$ "
                + "BEGIN IF NEW.delta = 77 THEN RAISE EXCEPTION 'Intentional test failure'; END IF; RETURN NEW; END $$").update();
        database.sql("CREATE TRIGGER " + functionName + " BEFORE INSERT ON stock_movement "
                + "FOR EACH ROW EXECUTE FUNCTION " + functionName + "()").update();
        String key = UUID.randomUUID().toString();
        var receiptRequest = request("ROLLBACK", 77, today.plusDays(2));
        try {
            var failure = receive(key, receiptRequest);
            assertThat(failure.getResponse().getStatus()).isEqualTo(500);
            assertThat(objectMapper.readTree(failure.getResponse().getContentAsString())
                    .get("code").asText()).isEqualTo("INTERNAL_ERROR");
            assertThat(receiptCount()).isZero();
            assertThat(database.sql("SELECT count(*) FROM inventory_batch WHERE product_id = ?")
                    .param(productId).query(Long.class).single()).isZero();
            assertThat(database.sql("SELECT inventory_revision FROM store WHERE id = ?")
                    .param(storeId).query(Long.class).single()).isEqualTo(previousRevision);
            assertThat(database.sql("SELECT count(*) FROM idempotency_record WHERE request_key = ?")
                    .param(key).query(Long.class).single()).isZero();
        } finally {
            database.sql("DROP TRIGGER " + functionName + " ON stock_movement").update();
            database.sql("DROP FUNCTION " + functionName + "()").update();
        }
        assertThat(receive(key, receiptRequest).getResponse().getStatus()).isEqualTo(201);
        assertThat(receiptCount()).isEqualTo(1);
    }

    @Test
    void resourcesFromAnotherStoreAreRejected() throws Exception {
        UUID otherStoreId = database.sql("""
                INSERT INTO store (name, timezone, currency)
                VALUES ('Other receiving store', 'Asia/Kolkata', 'INR') RETURNING id
                """).query(UUID.class).single();
        UUID otherSupplierId = database.sql("INSERT INTO supplier (store_id, name) VALUES (?, 'Other supplier') RETURNING id")
                .param(otherStoreId).query(UUID.class).single();
        try {
            var foreignRequest = new CreateReceiptRequest(productId, otherSupplierId, "FOREIGN", 10L,
                    "0.00", today, today.plusDays(2));
            assertThat(receive(UUID.randomUUID().toString(), foreignRequest).getResponse().getStatus()).isEqualTo(404);
            httpClient.perform(get("/api/v1/receipts/" + UUID.randomUUID())).andExpect(status().isNotFound());
            httpClient.perform(get("/api/v1/batches/" + UUID.randomUUID())).andExpect(status().isNotFound());
            httpClient.perform(get("/api/v1/batches").param("page", "-1")).andExpect(status().isBadRequest());
            httpClient.perform(get("/api/v1/batches").param("size", "0")).andExpect(status().isBadRequest());
            assertThat(receiptCount()).isZero();
        } finally {
            database.sql("DELETE FROM supplier WHERE id = ?").param(otherSupplierId).update();
            database.sql("DELETE FROM store WHERE id = ?").param(otherStoreId).update();
        }
    }
}
