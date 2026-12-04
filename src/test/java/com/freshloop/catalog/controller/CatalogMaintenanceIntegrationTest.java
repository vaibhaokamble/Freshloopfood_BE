package com.freshloop.catalog.controller;

import com.freshloop.FreshLoopApplication;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CatalogMaintenanceIntegrationTest {
    private static ConfigurableWebApplicationContext application;
    private static MockMvc httpClient;
    private static JdbcClient database;
    private static ObjectMapper objectMapper;
    private final List<UUID> productIdentifiers = new ArrayList<>();
    private final List<UUID> supplierIdentifiers = new ArrayList<>();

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

    private JsonNode data(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private JsonNode createProduct() throws Exception {
        var product = data(httpClient.perform(post("/api/v1/products").contentType("application/json")
                .content("{\"sku\":\"" + UUID.randomUUID() + "\",\"name\":\"Catalog milk\",\"unit\":\"packet\",\"sellingPrice\":\"30.00\"}"))
                .andExpect(status().isCreated()).andReturn());
        productIdentifiers.add(UUID.fromString(product.get("id").asText()));
        return product;
    }

    private JsonNode createSupplier() throws Exception {
        var result = httpClient.perform(post("/api/v1/suppliers").contentType("application/json")
                .content("{\"name\":\"Catalog dairy\",\"email\":\"qa@example.com\"}"))
                .andExpect(status().isCreated()).andReturn();
        var supplier = data(result);
        assertThat(result.getResponse().getHeader("Location")).isEqualTo("/api/v1/suppliers/" + supplier.get("id").asText());
        supplierIdentifiers.add(UUID.fromString(supplier.get("id").asText()));
        return supplier;
    }

    @AfterEach
    void removeFixtures() {
        for (UUID productId : productIdentifiers) {
            database.sql("DELETE FROM idempotency_record WHERE resource_id IN (SELECT id FROM receipt WHERE product_id = ?)").param(productId).update();
            database.sql("DELETE FROM audit_event WHERE entity_id IN (SELECT id FROM receipt WHERE product_id = ?)").param(productId).update();
            database.sql("DELETE FROM stock_movement WHERE receipt_id IN (SELECT id FROM receipt WHERE product_id = ?)").param(productId).update();
            database.sql("DELETE FROM inventory_batch WHERE product_id = ?").param(productId).update();
            database.sql("DELETE FROM receipt WHERE product_id = ?").param(productId).update();
            database.sql("DELETE FROM product WHERE id = ?").param(productId).update();
        }
        for (UUID supplierId : supplierIdentifiers)
            database.sql("DELETE FROM supplier WHERE id = ?").param(supplierId).update();
    }

    @Test
    void productPartialUpdatesValidateVersionsAndPreserveOmittedFields() throws Exception {
        var product = createProduct();
        String productPath = "/api/v1/products/" + product.get("id").asText();
        var updated = data(httpClient.perform(patch(productPath).contentType("application/json")
                .content("{\"name\":\" Updated milk \",\"unit\":\" bottle \",\"sellingPrice\":\"35\",\"active\":false,\"version\":0}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.message").value("Product updated successfully."))
                .andExpect(jsonPath("$.data.sku").value(product.get("sku").asText()))
                .andExpect(jsonPath("$.data.name").value("Updated milk"))
                .andExpect(jsonPath("$.data.unit").value("bottle"))
                .andExpect(jsonPath("$.data.sellingPrice").value("35.00"))
                .andExpect(jsonPath("$.data.active").value(false)).andReturn());
        long version = updated.get("version").asLong();
        assertThat(version).isGreaterThan(0);
        httpClient.perform(patch(productPath).contentType("application/json").content("{\"version\":"+version+"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(version));
        httpClient.perform(patch(productPath).contentType("application/json").content("{\"active\":true,\"version\":0}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
        for (String invalid : List.of("{}", "{\"version\":null}", "{\"version\":-1}",
                "{\"name\":null,\"version\":"+version+"}", "{\"unit\":\" \",\"version\":"+version+"}",
                "{\"sellingPrice\":\"0\",\"version\":"+version+"}", "{\"active\":null,\"version\":"+version+"}",
                "{\"sku\":\"CHANGED\",\"version\":"+version+"}", "{\"sellingPrice\":35,\"version\":"+version+"}")) {
            httpClient.perform(patch(productPath).contentType("application/json").content(invalid)).andExpect(status().isBadRequest());
        }
        httpClient.perform(get(productPath)).andExpect(jsonPath("$.data.name").value("Updated milk"));
    }

    @Test
    void unusedRecordsCanBeDeletedAfterVersionCheck() throws Exception {
        var product = createProduct();
        String productPath = "/api/v1/products/" + product.get("id").asText();
        var supplier = createSupplier();
        String supplierPath = "/api/v1/suppliers/" + supplier.get("id").asText();
        httpClient.perform(get(supplierPath)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.email").value("qa@example.com"));
        for (String path : List.of(productPath, supplierPath)) {
            httpClient.perform(delete(path)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
            httpClient.perform(delete(path).param("version", "-1")).andExpect(status().isBadRequest());
            httpClient.perform(delete(path).param("version", "9")).andExpect(status().isConflict());
            httpClient.perform(delete(path).param("version", "0")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value(200));
            httpClient.perform(get(path)).andExpect(status().isNotFound());
        }
    }

    @Test
    void receivedHistoryPreventsDeletionAndUnitChangesButAllowsDeactivation() throws Exception {
        var product = createProduct();
        var supplier = createSupplier();
        String productPath = "/api/v1/products/" + product.get("id").asText();
        String supplierPath = "/api/v1/suppliers/" + supplier.get("id").asText();
        String businessDate = data(httpClient.perform(get("/api/v1/receipts/context")).andReturn()).get("businessDate").asText();
        httpClient.perform(post("/api/v1/receipts").header("Idempotency-Key", UUID.randomUUID())
                .contentType("application/json").content("{\"productId\":\""+product.get("id").asText()+"\",\"supplierId\":\""+supplier.get("id").asText()+
                        "\",\"batchCode\":\"CRUD-HISTORY\",\"quantity\":40,\"unitCost\":\"22.00\",\"receivedOn\":\""+businessDate+"\",\"expiresOn\":\""+LocalDate.parse(businessDate).plusDays(4)+"\"}"))
                .andExpect(status().isCreated());
        long productVersion = data(httpClient.perform(get(productPath)).andReturn()).get("version").asLong();
        httpClient.perform(patch(productPath).contentType("application/json").content("{\"unit\":\"bottle\",\"version\":"+productVersion+"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("UNIT_LOCKED"));
        httpClient.perform(delete(productPath).param("version", Long.toString(productVersion)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PRODUCT_IN_USE"));
        httpClient.perform(delete(supplierPath).param("version", "0"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SUPPLIER_IN_USE"));
        httpClient.perform(patch(productPath).contentType("application/json").content("{\"active\":false,\"version\":"+productVersion+"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
        httpClient.perform(get("/api/v1/batches").param("productId", product.get("id").asText()))
                .andExpect(jsonPath("$.data.items[0].availableQuantity").value(40))
                .andExpect(jsonPath("$.data.items[0].eligibility").value("PRODUCT_INACTIVE"));
    }

    @Test
    void otherStoreRecordsCannotBeReadUpdatedOrDeleted() throws Exception {
        UUID otherStoreId = database.sql("INSERT INTO store(name,timezone,currency) VALUES('CRUD other store','Asia/Kolkata','INR') RETURNING id").query(UUID.class).single();
        UUID otherProductId = database.sql("INSERT INTO product(store_id,sku,name,unit,selling_price) VALUES(?,?,'Other product','packet',30) RETURNING id")
                .params(otherStoreId, UUID.randomUUID().toString().toUpperCase()).query(UUID.class).single();
        UUID otherSupplierId = database.sql("INSERT INTO supplier(store_id,name) VALUES(?,'Other supplier') RETURNING id").param(otherStoreId).query(UUID.class).single();
        try {
            httpClient.perform(patch("/api/v1/products/"+otherProductId).contentType("application/json").content("{\"name\":\"Changed\",\"version\":0}"))
                    .andExpect(status().isNotFound());
            for (String path : List.of("/api/v1/products/"+otherProductId, "/api/v1/suppliers/"+otherSupplierId)) {
                httpClient.perform(get(path)).andExpect(status().isNotFound());
                httpClient.perform(delete(path).param("version", "0")).andExpect(status().isNotFound());
            }
        } finally {
            database.sql("DELETE FROM product WHERE id = ?").param(otherProductId).update();
            database.sql("DELETE FROM supplier WHERE id = ?").param(otherSupplierId).update();
            database.sql("DELETE FROM store WHERE id = ?").param(otherStoreId).update();
        }
    }

    @Test
    void simultaneousEditsRequireReviewOfTheLatestVersion() throws Exception {
        var product = createProduct();
        String productPath = "/api/v1/products/" + product.get("id").asText();
        var start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstUpdate = executor.submit(() -> {
                start.await();
                return httpClient.perform(patch(productPath).contentType("application/json")
                        .content("{\"name\":\"First update\",\"version\":0}")).andReturn().getResponse().getStatus();
            });
            var secondUpdate = executor.submit(() -> {
                start.await();
                return httpClient.perform(patch(productPath).contentType("application/json")
                        .content("{\"name\":\"Second update\",\"version\":0}")).andReturn().getResponse().getStatus();
            });
            start.countDown();
            assertThat(List.of(firstUpdate.get(30, TimeUnit.SECONDS), secondUpdate.get(30, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
    }

    @Test
    void deletionRacingReceivingCannotEraseHistoryOrCreateDanglingReferences() throws Exception {
        for (String resource : List.of("products", "suppliers")) {
            var product = createProduct();
            var supplier = createSupplier();
            String businessDate = data(httpClient.perform(get("/api/v1/receipts/context")).andReturn()).get("businessDate").asText();
            String receiptBody = "{\"productId\":\""+product.get("id").asText()+"\",\"supplierId\":\""+supplier.get("id").asText()+
                    "\",\"batchCode\":\"DELETE-RACE\",\"quantity\":40,\"unitCost\":\"22.00\",\"receivedOn\":\""+businessDate+"\",\"expiresOn\":\""+LocalDate.parse(businessDate).plusDays(4)+"\"}";
            String recordId = (resource.equals("products") ? product : supplier).get("id").asText();
            var start = new CountDownLatch(1);
            try (var executor = Executors.newFixedThreadPool(2)) {
                var deletion = executor.submit(() -> {
                    start.await();
                    return httpClient.perform(delete("/api/v1/"+resource+"/"+recordId).param("version", "0"))
                            .andReturn().getResponse().getStatus();
                });
                var receiving = executor.submit(() -> {
                    start.await();
                    return httpClient.perform(post("/api/v1/receipts").header("Idempotency-Key", UUID.randomUUID())
                            .contentType("application/json").content(receiptBody)).andReturn().getResponse().getStatus();
                });
                start.countDown();
                int deletionStatus = deletion.get(30, TimeUnit.SECONDS);
                int receivingStatus = receiving.get(30, TimeUnit.SECONDS);
                assertThat(List.of(deletionStatus, receivingStatus)).isIn(List.of(200, 404), List.of(409, 201));
                long receiptCount = database.sql("SELECT count(*) FROM receipt WHERE product_id = ?")
                        .param(UUID.fromString(product.get("id").asText())).query(Long.class).single();
                assertThat(receiptCount).isEqualTo(receivingStatus == 201 ? 1 : 0);
            }
        }
    }
}
