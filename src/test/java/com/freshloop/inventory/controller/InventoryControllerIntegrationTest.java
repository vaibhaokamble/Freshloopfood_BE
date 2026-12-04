package com.freshloop.inventory.controller;

import com.freshloop.FreshLoopApplication;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class InventoryControllerIntegrationTest {
    private static ConfigurableWebApplicationContext application;
    private static MockMvc httpClient;
    private static JdbcClient database;
    private static ObjectMapper objectMapper;
    private UUID storeId;
    private UUID productId;
    private UUID supplierId;
    private UUID receiptId;
    private UUID batchId;

    @BeforeAll
    static void startApplication() {
        application = (ConfigurableWebApplicationContext) new SpringApplicationBuilder(FreshLoopApplication.class)
                .run("--server.port=0", "--server.address=127.0.0.1");
        httpClient = MockMvcBuilders.webAppContextSetup(application).build();
        database = application.getBean(JdbcClient.class);
        objectMapper = application.getBean(ObjectMapper.class);
    }

    @AfterAll
    static void closeApplication() { if (application != null) application.close(); }

    @BeforeEach
    void receiveFixtureStock() throws Exception {
        storeId = database.sql("SELECT id FROM store ORDER BY created_at,id LIMIT 1").query(UUID.class).single();
        productId = database.sql("INSERT INTO product(store_id,sku,name,unit,selling_price) VALUES(?,?,'Control test milk','packet',30) RETURNING id")
                .params(storeId, UUID.randomUUID().toString().toUpperCase()).query(UUID.class).single();
        supplierId = database.sql("INSERT INTO supplier(store_id,name) VALUES(?,'Control dairy') RETURNING id").param(storeId).query(UUID.class).single();
        var context = objectMapper.readTree(httpClient.perform(get("/api/v1/receipts/context")).andReturn().getResponse().getContentAsString()).get("data");
        String businessDate = context.get("businessDate").asText();
        var response = httpClient.perform(post("/api/v1/receipts").header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json").content("{\"productId\":\""+productId+"\",\"supplierId\":\""+supplierId+
                        "\",\"batchCode\":\"CONTROL-A\",\"quantity\":40,\"unitCost\":\"22.00\",\"receivedOn\":\""+businessDate+
                        "\",\"expiresOn\":\""+LocalDate.parse(businessDate).plusDays(5)+"\"}"))
                .andExpect(status().isCreated()).andReturn();
        var receipt = objectMapper.readTree(response.getResponse().getContentAsString()).get("data");
        receiptId = UUID.fromString(receipt.get("receiptId").asText());
        batchId = UUID.fromString(receipt.get("batchId").asText());
    }

    @AfterEach
    void removeFixtures() {
        database.sql("DELETE FROM audit_event WHERE entity_id IN (?,?)").params(receiptId,batchId).update();
        database.sql("DELETE FROM idempotency_record WHERE resource_id = ?").param(receiptId).update();
        database.sql("DELETE FROM stock_movement WHERE receipt_id = ?").param(receiptId).update();
        database.sql("DELETE FROM inventory_batch WHERE id = ?").param(batchId).update();
        database.sql("DELETE FROM receipt WHERE id = ?").param(receiptId).update();
        database.sql("DELETE FROM product WHERE id = ?").param(productId).update();
        database.sql("DELETE FROM supplier WHERE id = ?").param(supplierId).update();
    }

    private MvcResult changeStatus(String status, long version, String reason) throws Exception {
        return httpClient.perform(patch("/api/v1/batches/"+batchId+"/status").contentType("application/json")
                .content(objectMapper.writeValueAsString(java.util.Map.of("status",status,"version",version,"reason",reason)))).andReturn();
    }

    private long inventoryRevision() {
        return database.sql("SELECT inventory_revision FROM store WHERE id = ?").param(storeId).query(Long.class).single();
    }

    private long reviewCount() {
        return database.sql("SELECT count(*) FROM audit_event WHERE entity_id = ?").param(batchId).query(Long.class).single();
    }

    @Test
    void blockingAndUnblockingPreservePhysicalStockAndRecordReasons() throws Exception {
        long originalRevision = inventoryRevision();
        assertThat(changeStatus("BLOCKED",0,"  Packaging inspection  ").getResponse().getStatus()).isEqualTo(200);
        httpClient.perform(get("/api/v1/batches/"+batchId)).andExpect(jsonPath("$.data.status").value("BLOCKED"))
                .andExpect(jsonPath("$.data.eligibility").value("BLOCKED"))
                .andExpect(jsonPath("$.data.availableQuantity").value(40)).andExpect(jsonPath("$.data.version").value(1));
        assertThat(changeStatus("ACTIVE",1,"Inspection completed").getResponse().getStatus()).isEqualTo(200);
        httpClient.perform(get("/api/v1/batches/"+batchId)).andExpect(jsonPath("$.data.eligibility").value("ELIGIBLE"))
                .andExpect(jsonPath("$.data.availableQuantity").value(40)).andExpect(jsonPath("$.data.receivedQuantity").value(40));
        httpClient.perform(get("/api/v1/batches/"+batchId+"/movements")).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.items[0].delta").value(40));
        httpClient.perform(get("/api/v1/batches/"+batchId+"/status-changes")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.items[0].reason").value("Inspection completed"))
                .andExpect(jsonPath("$.data.items[0].previousStatus").value("BLOCKED"))
                .andExpect(jsonPath("$.data.items[1].reason").value("Packaging inspection"));
        assertThat(inventoryRevision()).isEqualTo(originalRevision+2);
        assertThat(reviewCount()).isEqualTo(2);
    }

    @Test
    void staleReviewsFailAndCurrentIdenticalStatusIsANoOp() throws Exception {
        assertThat(changeStatus("BLOCKED",0,"Inspection").getResponse().getStatus()).isEqualTo(200);
        long revision = inventoryRevision();
        assertThat(changeStatus("BLOCKED",1,"Same status").getResponse().getStatus()).isEqualTo(200);
        assertThat(inventoryRevision()).isEqualTo(revision);
        assertThat(reviewCount()).isEqualTo(1);
        var conflict = changeStatus("ACTIVE",0,"Outdated screen");
        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertThat(objectMapper.readTree(conflict.getResponse().getContentAsString()).get("code").asText()).isEqualTo("VERSION_CONFLICT");
    }

    @Test
    void invalidStatusReviewsAndParametersAreRejected() throws Exception {
        for (String invalid : List.of("{}", "{\"status\":\"BLOCKED\",\"reason\":\" \",\"version\":0}",
                "{\"status\":\"UNKNOWN\",\"reason\":\"Inspection\",\"version\":0}",
                "{\"status\":\"BLOCKED\",\"reason\":\"Inspection\",\"version\":-1}",
                "{\"status\":\"BLOCKED\",\"reason\":\"Inspection\",\"version\":\"0\"}",
                "{\"status\":\"BLOCKED\",\"reason\":\"Inspection\",\"version\":0,\"availableQuantity\":0}",
                "{\"status\":\"BLOCKED\",\"reason\":\""+"x".repeat(501)+"\",\"version\":0}")) {
            httpClient.perform(patch("/api/v1/batches/"+batchId+"/status").contentType("application/json").content(invalid))
                    .andExpect(status().isBadRequest());
        }
        httpClient.perform(get("/api/v1/batches").param("status","UNKNOWN")).andExpect(status().isBadRequest());
        httpClient.perform(get("/api/v1/batches/"+batchId+"/status-changes").param("size","0")).andExpect(status().isBadRequest());
        httpClient.perform(patch("/api/v1/batches/"+UUID.randomUUID()+"/status").contentType("application/json")
                .content("{\"status\":\"BLOCKED\",\"reason\":\"Inspection\",\"version\":0}")).andExpect(status().isNotFound());
        assertThat(reviewCount()).isZero();
    }

    @Test
    void inventoryFiltersUseStatusProductAndEmptyStockWithoutChangingCounts() throws Exception {
        assertThat(changeStatus("BLOCKED",0,"Inspection").getResponse().getStatus()).isEqualTo(200);
        httpClient.perform(get("/api/v1/batches").param("productId",productId.toString()).param("status","BLOCKED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        httpClient.perform(get("/api/v1/batches").param("productId",productId.toString()).param("status","ACTIVE"))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        httpClient.perform(get("/api/v1/batches").param("status","BLOCKED"))
                .andExpect(jsonPath("$.data.items[0].id").value(batchId.toString()));
        // Synthetic empty-stock fixture exercises a filter reserved for later sale/waste deductions.
        database.sql("UPDATE inventory_batch SET available_quantity = 0 WHERE id = ?").param(batchId).update();
        httpClient.perform(get("/api/v1/batches").param("productId",productId.toString()))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        httpClient.perform(get("/api/v1/batches").param("productId",productId.toString()).param("includeEmpty","true").param("status","BLOCKED"))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void unblockingExpiredStockDoesNotRestoreEligibility() throws Exception {
        assertThat(changeStatus("BLOCKED",0,"Inspection").getResponse().getStatus()).isEqualTo(200);
        LocalDate businessDate = LocalDate.parse(objectMapper.readTree(httpClient.perform(get("/api/v1/receipts/context"))
                .andReturn().getResponse().getContentAsString()).get("data").get("businessDate").asText());
        database.sql("UPDATE inventory_batch SET received_on = ?, expires_on = ? WHERE id = ?")
                .params(businessDate.minusDays(2),businessDate,batchId).update();
        var result = changeStatus("ACTIVE",1,"Reviewed expired stock");
        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("data").get("eligibility").asText()).isEqualTo("DATE_INELIGIBLE");
        assertThat(objectMapper.readTree(result.getResponse().getContentAsString()).get("data").get("availableQuantity").asLong()).isEqualTo(40);
    }

    @Test
    void simultaneousReviewsProduceOneStatusChange() throws Exception {
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> {start.await();return changeStatus("BLOCKED",0,"First inspection").getResponse().getStatus();});
            var second = executor.submit(() -> {start.await();return changeStatus("BLOCKED",0,"Second inspection").getResponse().getStatus();});
            start.countDown();
            assertThat(List.of(first.get(30,TimeUnit.SECONDS),second.get(30,TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }
        assertThat(reviewCount()).isEqualTo(1);
    }

    @Test
    void failedAuditRollsBackBatchVersionAndRevision() throws Exception {
        String trigger = "reject_review_"+UUID.randomUUID().toString().replace("-","");
        database.sql("CREATE FUNCTION "+trigger+"() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action = 'BLOCK_BATCH' THEN RAISE EXCEPTION 'Intentional audit failure'; END IF; RETURN NEW; END $$").update();
        database.sql("CREATE TRIGGER "+trigger+" BEFORE INSERT ON audit_event FOR EACH ROW EXECUTE FUNCTION "+trigger+"()").update();
        long revision = inventoryRevision();
        try {
            assertThat(changeStatus("BLOCKED",0,"Inspection").getResponse().getStatus()).isEqualTo(500);
            httpClient.perform(get("/api/v1/batches/"+batchId)).andExpect(jsonPath("$.data.status").value("ACTIVE"))
                    .andExpect(jsonPath("$.data.version").value(0));
            assertThat(inventoryRevision()).isEqualTo(revision);
            assertThat(reviewCount()).isZero();
        } finally {
            database.sql("DROP TRIGGER "+trigger+" ON audit_event").update();
            database.sql("DROP FUNCTION "+trigger+"()").update();
        }
        assertThat(changeStatus("BLOCKED",0,"Inspection").getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    void anotherStoresBatchCannotBeInspectedOrReviewed() throws Exception {
        // Select a separate development store so the existing fixture becomes an inaccessible resource.
        UUID selectedStoreId = database.sql("INSERT INTO store(name,timezone,currency,created_at) VALUES('Control isolation store','Asia/Kolkata','INR','1900-01-01T00:00:00Z') RETURNING id")
                .query(UUID.class).single();
        database.sql("INSERT INTO app_user(store_id,username,password_hash,role,active) VALUES(?,?,'!disabled!','ADMIN',false)")
                .params(selectedStoreId,"local-development-"+selectedStoreId).update();
        try {
            httpClient.perform(get("/api/v1/batches/"+batchId)).andExpect(status().isNotFound());
            httpClient.perform(get("/api/v1/batches/"+batchId+"/status-changes")).andExpect(status().isNotFound());
            assertThat(changeStatus("BLOCKED",0,"Other store review").getResponse().getStatus()).isEqualTo(404);
            assertThat(reviewCount()).isZero();
        } finally {
            database.sql("DELETE FROM app_user WHERE store_id = ?").param(selectedStoreId).update();
            database.sql("DELETE FROM store WHERE id = ?").param(selectedStoreId).update();
        }
    }
}
