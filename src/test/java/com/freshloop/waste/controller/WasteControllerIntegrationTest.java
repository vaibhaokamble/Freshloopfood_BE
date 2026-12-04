package com.freshloop.waste.controller;

import com.freshloop.FreshLoopApplication;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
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

class WasteControllerIntegrationTest {
    private static final String WASTE_URL = "/api/v1/waste";
    private static final String INITIAL_TIME = "2026-12-04T19:30:00Z";
    private static final LocalDate STORE_TODAY = LocalDate.of(2026, 12, 5);

    private static ConfigurableWebApplicationContext application;
    private static MockMvc httpClient;
    private static JdbcClient database;
    private static ObjectMapper objectMapper;
    private static MutableClock clock;

    private UUID storeId;
    private UUID productId;
    private UUID supplierId;
    private String sku;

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
        storeId = database.sql("SELECT id FROM store ORDER BY created_at, id LIMIT 1").query(UUID.class).single();
        sku = newKey().toUpperCase(Locale.ROOT);
        productId = insertProduct(sku);
        supplierId = database.sql("INSERT INTO supplier (store_id, name) VALUES (?, 'Waste dairy') RETURNING id")
                .param(storeId).query(UUID.class).single();
    }

    @AfterEach
    void removeFixtures() {
        if (productId != null) {
            removeProductFixtures(productId);
        }
        if (supplierId != null) {
            database.sql("DELETE FROM supplier WHERE id = ?").param(supplierId).update();
        }
    }

    @Test
    void recordingWastePersistsTheCostSnapshotAndUpdatesStockOnce() throws Exception {
        JsonNode receipt = receive(productId, "DAIRY-1", 5, "22.00", STORE_TODAY.plusDays(3));
        UUID batchId = id(receipt, "batchId");
        long previousRevision = revision();
        var response = recordWaste(newKey(), batchId, 2, "DAMAGED", "  Broken seal  ");

        assertThat(response.getResponse().getStatus()).isEqualTo(201);
        JsonNode waste = data(response);
        UUID wasteId = id(waste, "id");
        String location = WASTE_URL + "/" + wasteId;
        assertThat(response.getResponse().getHeader("Location")).isEqualTo(location);
        assertThat(response.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("false");
        assertThat(id(waste, "batchId")).isEqualTo(batchId);
        assertThat(id(waste, "productId")).isEqualTo(productId);
        assertThat(waste.path("productName").asText()).isEqualTo("Waste milk");
        assertThat(waste.path("sku").asText()).isEqualTo(sku);
        assertThat(waste.path("unit").asText()).isEqualTo("packet");
        assertThat(waste.path("batchCode").asText()).isEqualTo("DAIRY-1");
        assertThat(waste.path("quantity").asLong()).isEqualTo(2);
        assertThat(waste.path("reason").asText()).isEqualTo("DAMAGED");
        assertThat(waste.path("note").asText()).isEqualTo("Broken seal");
        assertThat(waste.path("unitCost").asText()).isEqualTo("22.00");
        assertThat(waste.path("totalCost").asText()).isEqualTo("44.00");
        assertThat(waste.path("createdAt").asText()).isEqualTo(INITIAL_TIME);
        assertThat(id(waste, "createdBy")).isEqualTo(id(receipt, "createdBy"));
        assertThat(waste.path("actorLabel").asText()).isEqualTo(receipt.path("actorLabel").asText());

        assertThat(balance(batchId)).isEqualTo(3);
        assertThat(revision()).isEqualTo(previousRevision + 1);
        assertThat(database.sql("SELECT delta FROM stock_movement WHERE waste_event_id = ? AND type = 'WASTE'")
                .param(wasteId).query(Long.class).single()).isEqualTo(-2);
        assertThat(database.sql("SELECT action FROM audit_event WHERE entity_id = ?")
                .param(wasteId).query(String.class).single()).isEqualTo("RECORD_WASTE");
        assertReconciled(batchId);

        var movementResult = httpClient.perform(get("/api/v1/batches/{id}/movements", batchId))
                .andExpect(status().isOk()).andReturn();
        var wasteMovements = new ArrayList<JsonNode>();
        for (JsonNode movement : data(movementResult).path("items")) {
            if ("WASTE".equals(movement.path("type").asText())) wasteMovements.add(movement);
        }
        assertThat(wasteMovements).hasSize(1);
        assertThat(wasteMovements.getFirst().path("delta").asLong()).isEqualTo(-2);
        assertThat(wasteMovements.getFirst().path("wasteEventId").asText()).isEqualTo(wasteId.toString());

        database.sql("UPDATE product SET name = 'Renamed milk' WHERE id = ?").param(productId).update();
        closeApplication();
        startApplication();
        var historyDetail = httpClient.perform(get(location)).andExpect(status().isOk()).andReturn();
        assertThat(data(historyDetail)).isEqualTo(waste);
    }

    @Test
    void inactiveProductAndBlockedOrExpiredBatchesCanStillBeDisposedOf() throws Exception {
        UUID blockedBatch = id(receive("BLOCKED", 3), "batchId");
        UUID expiringBatch = id(receive(productId, "EXPIRING", 3, "22.00", STORE_TODAY.plusDays(1)), "batchId");
        httpClient.perform(patch("/api/v1/batches/{id}/status", blockedBatch)
                        .contentType("application/json")
                        .content("""
                                {"status":"BLOCKED","reason":"Inspection","version":0}
                                """))
                .andExpect(status().isOk());
        database.sql("UPDATE product SET active = false WHERE id = ?").param(productId).update();
        clock.setInstant("2026-12-05T18:30:00Z");

        assertThat(recordWaste(newKey(), blockedBatch, 1, "SPOILED", null).getResponse().getStatus())
                .isEqualTo(201);
        assertThat(recordWaste(newKey(), expiringBatch, 1, "EXPIRED", null).getResponse().getStatus())
                .isEqualTo(201);
        assertThat(balance(blockedBatch)).isEqualTo(2);
        assertThat(balance(expiringBatch)).isEqualTo(2);
        assertReconciled(blockedBatch);
        assertReconciled(expiringBatch);
    }

    @Test
    void expiredReasonIsRejectedUntilTheStoreReachesTheExpiryDate() throws Exception {
        UUID batchId = id(receive(productId, "MIDNIGHT", 5, "22.00", STORE_TODAY.plusDays(1)), "batchId");
        String key = newKey();
        long previousRevision = revision();
        clock.setInstant("2026-12-05T18:29:59Z");

        assertThat(recordWaste(key, batchId, 1, "EXPIRED", null).getResponse().getStatus()).isEqualTo(400);
        assertNoWasteWrite(batchId, key, previousRevision);

        clock.setInstant("2026-12-05T18:30:00Z");
        assertThat(recordWaste(key, batchId, 1, "EXPIRED", null).getResponse().getStatus()).isEqualTo(201);
        assertThat(balance(batchId)).isEqualTo(4);
        assertReconciled(batchId);
    }

    @Test
    void invalidPayloadsAndIdempotencyKeysLeaveStockUntouched() throws Exception {
        UUID batchId = id(receive("VALIDATION", 5), "batchId");
        long previousRevision = revision();
        String key = newKey();
        String normalBody = wasteJson(batchId, 1, "DAMAGED", null);
        for (String invalidBody : List.of(
                "{}",
                wasteJson("not-a-uuid", 1, "DAMAGED", null),
                wasteJson(batchId, 0, "DAMAGED", null),
                wasteJson(batchId, 1_000_001, "DAMAGED", null),
                wasteJson(batchId, 1.5, "DAMAGED", null),
                wasteJson(batchId, "1", "DAMAGED", null),
                wasteJson(batchId, 1, "DISCARDED", null),
                wasteJson(batchId, 1, "OTHER", null),
                wasteJson(batchId, 1, "OTHER", " \t \n "),
                wasteJson(batchId, 1, "OTHER", "x".repeat(501)),
                normalBody.replace("}", ",\"unitCost\":\"1.00\"}"))) {
            assertThat(postWaste(key, invalidBody).getResponse().getStatus()).as(invalidBody).isEqualTo(400);
        }
        assertThat(postWaste(null, normalBody).getResponse().getStatus()).isEqualTo(400);
        assertThat(postWaste("invalid key", normalBody).getResponse().getStatus()).isEqualTo(400);
        assertNoWasteWrite(batchId, key, previousRevision);
    }

    @Test
    void shortageDoesNotConsumeStockFromAnotherBatchOrReserveTheKey() throws Exception {
        UUID batchId = id(receive("LIMITED", 5), "batchId");
        UUID otherBatchId = id(receive("EXTRA", 5), "batchId");
        String key = newKey();
        long previousRevision = revision();

        var failure = recordWaste(key, batchId, 6, "DAMAGED", null);
        assertThat(failure.getResponse().getStatus()).isEqualTo(409);
        assertThat(balance(otherBatchId)).isEqualTo(5);
        assertNoWasteWrite(batchId, key, previousRevision);

        assertThat(recordWaste(key, batchId, 5, "DAMAGED", null).getResponse().getStatus()).isEqualTo(201);
        assertThat(balance(batchId)).isZero();
        assertReconciled(batchId);
    }

    @Test
    void simultaneousAndSequentialRetriesReplayOneWasteEvent() throws Exception {
        UUID batchId = id(receive("RETRY", 5), "batchId");
        String key = newKey();
        long previousRevision = revision();
        var responses = race(
                () -> recordWaste(key, batchId, 4, "OTHER", "  Packaging damage  "),
                () -> recordWaste(key, batchId, 4, "OTHER", "Packaging damage"));

        assertThat(responses).extracting(response -> response.getResponse().getStatus()).containsExactly(201, 201);
        assertThat(responses).extracting(response -> response.getResponse().getHeader("Idempotency-Replayed"))
                .containsExactlyInAnyOrder("false", "true");
        JsonNode original = data(responses.getFirst());
        assertThat(data(responses.getLast())).isEqualTo(original);
        assertThat(responses.getFirst().getResponse().getHeader("Location"))
                .isEqualTo(responses.getLast().getResponse().getHeader("Location"));

        var retry = recordWaste(key, batchId, 4, "OTHER", "Packaging damage");
        assertThat(retry.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("true");
        assertThat(data(retry)).isEqualTo(original);
        var changed = recordWaste(key, batchId, 4, "OTHER", "Another explanation");
        assertThat(changed.getResponse().getStatus()).isEqualTo(409);
        assertThat(body(changed).path("code").asText()).isEqualTo("IDEMPOTENCY_CONFLICT");
        assertThat(wasteCount()).isEqualTo(1);
        assertThat(balance(batchId)).isEqualTo(1);
        assertThat(revision()).isEqualTo(previousRevision + 1);
        assertReconciled(batchId);
    }

    @Test
    void separateWasteRequestsCannotDeductMoreThanTheBatchHolds() throws Exception {
        UUID batchId = id(receive("WASTE-RACE", 5), "batchId");
        long previousRevision = revision();
        var responses = race(
                () -> recordWaste(newKey(), batchId, 4, "DAMAGED", null),
                () -> recordWaste(newKey(), batchId, 4, "SPOILED", null));

        assertThat(responses).extracting(response -> response.getResponse().getStatus())
                .containsExactlyInAnyOrder(201, 409);
        assertThat(wasteCount()).isEqualTo(1);
        assertThat(balance(batchId)).isEqualTo(1);
        assertThat(revision()).isEqualTo(previousRevision + 1);
        assertReconciled(batchId);
    }

    @Test
    void competingSaleAndWasteRequestsShareTheSameBatchBalance() throws Exception {
        UUID batchId = id(receive("SALE-RACE", 5), "batchId");
        long previousRevision = revision();
        var responses = race(
                () -> recordWaste(newKey(), batchId, 4, "DAMAGED", null),
                () -> httpClient.perform(post("/api/v1/sales")
                                .header("Idempotency-Key", newKey()).contentType("application/json")
                                .content(objectMapper.writeValueAsString(Map.of("productId", productId, "quantity", 4))))
                        .andReturn());

        assertThat(responses).extracting(response -> response.getResponse().getStatus())
                .containsExactlyInAnyOrder(201, 409);
        assertThat(balance(batchId)).isEqualTo(1);
        assertThat(revision()).isEqualTo(previousRevision + 1);
        assertReconciled(batchId);
    }

    @Test
    void movementFailureRollsBackTheWasteAndItsDeduction() throws Exception {
        UUID batchId = id(receive("MOVEMENT-ROLLBACK", 5), "batchId");
        assertRollback(batchId, "stock_movement", "NEW.type = 'WASTE' AND NEW.batch_id = '" + batchId + "'");
    }

    @Test
    void auditFailureRollsBackTheWasteAndItsMovement() throws Exception {
        UUID batchId = id(receive("AUDIT-ROLLBACK", 5), "batchId");
        assertRollback(batchId, "audit_event",
                "NEW.action = 'RECORD_WASTE' AND NEW.after_json->>'batchId' = '" + batchId + "'");
    }

    @Test
    void zeroCostIsRecordedAndOverflowLeavesNoWasteWrite() throws Exception {
        UUID freeBatch = id(receive(productId, "ZERO-COST", 5, "0.00", STORE_TODAY.plusDays(3)), "batchId");
        var freeResponse = recordWaste(newKey(), freeBatch, 2, "DAMAGED", "   ");
        assertThat(freeResponse.getResponse().getStatus()).isEqualTo(201);
        assertThat(data(freeResponse).path("unitCost").asText()).isEqualTo("0.00");
        assertThat(data(freeResponse).path("totalCost").asText()).isEqualTo("0.00");
        assertThat(data(freeResponse).path("note").isNull()).isTrue();

        UUID expensiveBatch = id(receive(productId, "HIGH-COST", 5, "999999999999.99", STORE_TODAY.plusDays(3)), "batchId");
        String key = newKey();
        long previousRevision = revision();
        var overflow = recordWaste(key, expensiveBatch, 2, "DAMAGED", null);
        assertThat(overflow.getResponse().getStatus()).isEqualTo(400);
        assertThat(balance(expensiveBatch)).isEqualTo(5);
        assertThat(wasteCount()).isEqualTo(1);
        assertThat(revision()).isEqualTo(previousRevision);
        assertThat(retryCount(key)).isZero();
        assertReconciled(expensiveBatch);

        var atLimit = recordWaste(key, expensiveBatch, 1, "DAMAGED", null);
        assertThat(atLimit.getResponse().getStatus()).isEqualTo(201);
        assertThat(data(atLimit).path("totalCost").asText()).isEqualTo("999999999999.99");
    }

    @Test
    void historyFiltersByStoreLocalDayAndProductBeforePaginatingNewestFirst() throws Exception {
        UUID batchId = id(receive("HISTORY", 5), "batchId");
        UUID otherProductId = insertProduct(newKey().toUpperCase(Locale.ROOT));
        try {
            UUID otherBatchId = id(receive(otherProductId, "OTHER-PRODUCT", 5, "22.00", STORE_TODAY.plusDays(3)), "batchId");
            clock.setInstant("2026-12-05T18:29:59Z");
            UUID firstId = recordAndReadId(batchId);
            clock.setInstant("2026-12-05T18:30:00Z");
            UUID secondId = recordAndReadId(batchId);
            recordAndReadId(otherBatchId);

            httpClient.perform(get(WASTE_URL).param("productId", productId.toString())
                            .param("from", "2026-12-05").param("to", "2026-12-05"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value(firstId.toString()));
            httpClient.perform(get(WASTE_URL).param("productId", productId.toString())
                            .param("from", "2026-12-06").param("to", "2026-12-06"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value(secondId.toString()));
            httpClient.perform(get(WASTE_URL).param("productId", productId.toString()).param("size", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].id").value(secondId.toString()));
            httpClient.perform(get(WASTE_URL).param("productId", productId.toString()).param("page", "1").param("size", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items[0].id").value(firstId.toString()));
        } finally {
            removeProductFixtures(otherProductId);
        }
    }

    @Test
    void historyValidatesCalendarYearsDateRangeAndPagination() throws Exception {
        for (String[] dates : List.of(
                new String[]{"2026-12-06", "2026-12-05"},
                new String[]{"2025-01-01", "2026-01-02"},
                new String[]{LocalDate.MIN.toString(), "2026-12-05"},
                new String[]{"2026-12-05", LocalDate.MAX.toString()},
                new String[]{"0000-12-31", "0001-01-01"},
                new String[]{"9999-12-31", "+10000-01-01"})) {
            httpClient.perform(get(WASTE_URL).param("from", dates[0]).param("to", dates[1]))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        httpClient.perform(get(WASTE_URL).param("to", LocalDate.MIN.toString())).andExpect(status().isBadRequest());
        httpClient.perform(get(WASTE_URL).param("page", "-1")).andExpect(status().isBadRequest());
        httpClient.perform(get(WASTE_URL).param("size", "0")).andExpect(status().isBadRequest());
        httpClient.perform(get(WASTE_URL).param("page", "2147483647").param("size", "2"))
                .andExpect(status().isBadRequest());
        httpClient.perform(get(WASTE_URL).param("from", "2025-01-01").param("to", "2026-01-01"))
                .andExpect(status().isOk());
        for (String date : List.of("0001-01-01", "9999-12-31")) {
            httpClient.perform(get(WASTE_URL).param("from", date).param("to", date))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void selectedStoreCannotWriteOrReadAnotherStoresWaste() throws Exception {
        UUID batchId = id(receive("STORE-ISOLATION", 5), "batchId");
        UUID wasteId = recordAndReadId(batchId);
        UUID otherStore = database.sql("""
                INSERT INTO store (name, timezone, currency, created_at)
                VALUES ('Waste isolation', 'Asia/Kolkata', 'INR', '1900-01-01T00:00:00Z') RETURNING id
                """).query(UUID.class).single();
        try {
            database.sql("""
                    INSERT INTO app_user (store_id, username, password_hash, role, active)
                    VALUES (?, ?, '!disabled!', 'ADMIN', false)
                    """).params(otherStore, "local-development-" + otherStore).update();
            assertThat(recordWaste(newKey(), batchId, 1, "DAMAGED", null).getResponse().getStatus()).isEqualTo(404);
            httpClient.perform(get(WASTE_URL + "/{id}", wasteId)).andExpect(status().isNotFound());
            httpClient.perform(get(WASTE_URL)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(0));
            assertThat(balance(batchId)).isEqualTo(4);
        } finally {
            database.sql("DELETE FROM app_user WHERE store_id = ?").param(otherStore).update();
            database.sql("DELETE FROM store WHERE id = ?").param(otherStore).update();
        }
    }

    private void assertRollback(UUID batchId, String table, String condition) throws Exception {
        String key = newKey();
        long previousRevision = revision();
        String trigger = "reject_waste_" + newKey().replace("-", "");
        database.sql("""
                CREATE FUNCTION %s() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN
                    IF %s THEN RAISE EXCEPTION 'Intentional waste write failure'; END IF;
                    RETURN NEW;
                END $$
                """.formatted(trigger, condition)).update();
        try {
            database.sql("CREATE TRIGGER %s BEFORE INSERT ON %s FOR EACH ROW EXECUTE FUNCTION %s()"
                    .formatted(trigger, table, trigger)).update();
            try {
                assertThat(recordWaste(key, batchId, 2, "DAMAGED", null).getResponse().getStatus()).isEqualTo(500);
                assertNoWasteWrite(batchId, key, previousRevision);
            } finally {
                database.sql("DROP TRIGGER " + trigger + " ON " + table).update();
            }
        } finally {
            database.sql("DROP FUNCTION " + trigger + "()").update();
        }
        assertThat(recordWaste(key, batchId, 2, "DAMAGED", null).getResponse().getStatus()).isEqualTo(201);
        assertThat(balance(batchId)).isEqualTo(3);
        assertReconciled(batchId);
    }

    private void assertNoWasteWrite(UUID batchId, String key, long previousRevision) {
        assertThat(wasteCount()).isZero();
        assertThat(balance(batchId)).isEqualTo(5);
        assertThat(revision()).isEqualTo(previousRevision);
        assertThat(retryCount(key)).isZero();
        assertReconciled(batchId);
    }

    private UUID recordAndReadId(UUID batchId) throws Exception {
        var result = recordWaste(newKey(), batchId, 1, "DAMAGED", null);
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        return id(data(result), "id");
    }

    private UUID insertProduct(String productSku) {
        return database.sql("""
                INSERT INTO product (store_id, sku, name, unit, selling_price)
                VALUES (?, ?, 'Waste milk', 'packet', 30) RETURNING id
                """).params(storeId, productSku).query(UUID.class).single();
    }

    private JsonNode receive(String code, long quantity) throws Exception {
        return receive(productId, code, quantity, "22.00", STORE_TODAY.plusDays(3));
    }

    private JsonNode receive(UUID receivedProduct, String code, long quantity, String cost, LocalDate expiresOn)
            throws Exception {
        var receipt = httpClient.perform(post("/api/v1/receipts")
                        .header("Idempotency-Key", newKey()).contentType("application/json")
                        .content(objectMapper.writeValueAsString(Map.of(
                                "productId", receivedProduct, "supplierId", supplierId, "batchCode", code,
                                "quantity", quantity, "unitCost", cost, "receivedOn", STORE_TODAY, "expiresOn", expiresOn))))
                .andExpect(status().isCreated()).andReturn();
        return data(receipt);
    }

    private MvcResult recordWaste(String key, UUID batchId, long quantity, String reason, String note) throws Exception {
        return postWaste(key, wasteJson(batchId, quantity, reason, note));
    }

    private MvcResult postWaste(String key, String payload) throws Exception {
        var request = post(WASTE_URL).contentType("application/json").content(payload);
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return httpClient.perform(request).andReturn();
    }

    private String wasteJson(Object batchId, Object quantity, String reason, String note) {
        var payload = objectMapper.createObjectNode();
        payload.put("batchId", batchId.toString());
        payload.set("quantity", objectMapper.valueToTree(quantity));
        payload.put("reason", reason);
        if (note != null) {
            payload.put("note", note);
        }
        return payload.toString();
    }

    private JsonNode body(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private JsonNode data(MvcResult result) throws Exception {
        return body(result).path("data");
    }

    private static UUID id(JsonNode json, String field) {
        return UUID.fromString(json.path(field).asText());
    }

    private static String newKey() {
        return UUID.randomUUID().toString();
    }

    private long balance(UUID batchId) {
        return database.sql("SELECT available_quantity FROM inventory_batch WHERE id = ?")
                .param(batchId).query(Long.class).single();
    }

    private long revision() {
        return database.sql("SELECT inventory_revision FROM store WHERE id = ?").param(storeId).query(Long.class).single();
    }

    private long wasteCount() {
        return database.sql("SELECT count(*) FROM waste_event WHERE product_id = ?")
                .param(productId).query(Long.class).single();
    }

    private long retryCount(String key) {
        return database.sql("SELECT count(*) FROM idempotency_record WHERE request_key = ?")
                .param(key).query(Long.class).single();
    }

    private void assertReconciled(UUID batchId) {
        long movementTotal = database.sql("SELECT coalesce(sum(delta), 0) FROM stock_movement WHERE batch_id = ?")
                .param(batchId).query(Long.class).single();
        assertThat(balance(batchId)).isEqualTo(movementTotal);
    }

    private void removeProductFixtures(UUID fixtureProduct) {
        database.sql("""
                DELETE FROM stock_movement WHERE batch_id IN (SELECT id FROM inventory_batch WHERE product_id = ?)
                """).param(fixtureProduct).update();
        if (database.sql("SELECT to_regclass('waste_event') IS NOT NULL").query(Boolean.class).single()) {
            removeRecordMetadata("waste_event", fixtureProduct);
            database.sql("DELETE FROM waste_event WHERE product_id = ?").param(fixtureProduct).update();
        }
        if (database.sql("SELECT to_regclass('sale') IS NOT NULL").query(Boolean.class).single()) {
            removeRecordMetadata("sale", fixtureProduct);
            database.sql("DELETE FROM sale_allocation WHERE sale_id IN (SELECT id FROM sale WHERE product_id = ?)")
                    .param(fixtureProduct).update();
            database.sql("DELETE FROM sale WHERE product_id = ?").param(fixtureProduct).update();
        }
        removeRecordMetadata("receipt", fixtureProduct);
        database.sql("""
                DELETE FROM audit_event WHERE entity_id IN (SELECT id FROM inventory_batch WHERE product_id = ?)
                """).param(fixtureProduct).update();
        database.sql("DELETE FROM inventory_batch WHERE product_id = ?").param(fixtureProduct).update();
        database.sql("DELETE FROM receipt WHERE product_id = ?").param(fixtureProduct).update();
        database.sql("DELETE FROM product WHERE id = ?").param(fixtureProduct).update();
    }

    private void removeRecordMetadata(String table, UUID fixtureProduct) {
        database.sql("DELETE FROM audit_event WHERE entity_id IN (SELECT id FROM " + table + " WHERE product_id = ?)")
                .param(fixtureProduct).update();
        database.sql("DELETE FROM idempotency_record WHERE resource_id IN (SELECT id FROM " + table + " WHERE product_id = ?)")
                .param(fixtureProduct).update();
    }

    private static List<MvcResult> race(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return first.call();
            });
            var secondResult = executor.submit(() -> {
                start.await(10, TimeUnit.SECONDS);
                return second.call();
            });
            return List.of(firstResult.get(30, TimeUnit.SECONDS), secondResult.get(30, TimeUnit.SECONDS));
        }
    }

    @TestConfiguration
    static class ClockConfiguration {
        @Bean
        @Primary
        MutableClock wasteTestClock() {
            return new MutableClock(new AtomicReference<>(Instant.parse(INITIAL_TIME)), ZoneOffset.UTC);
        }
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> currentInstant;
        private final ZoneId zone;

        MutableClock(AtomicReference<Instant> currentInstant, ZoneId zone) {
            this.currentInstant = currentInstant;
            this.zone = zone;
        }

        void setInstant(String instant) {
            currentInstant.set(Instant.parse(instant));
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
