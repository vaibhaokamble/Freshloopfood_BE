package com.freshloop.supplier.controller;

import com.freshloop.FreshLoopApplication;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SupplierControllerIntegrationTest {
    private static final String SUPPLIERS = "/api/v1/suppliers";
    private static final String CREATE_SUPPLIER = """
            {"name":" Sunrise Dairy ","contactName":" Anita ","email":"anita@example.com","phone":"+91 90000 00000"}
            """;

    private ConfigurableWebApplicationContext startApplication() {
        return (ConfigurableWebApplicationContext) new SpringApplicationBuilder(FreshLoopApplication.class)
                .run("--server.port=0", "--server.address=127.0.0.1");
    }

    private MockMvc createHttpClient(ConfigurableWebApplicationContext application) {
        return MockMvcBuilders.webAppContextSetup(application).build();
    }

    @Test
    void suppliersPersistAndSupportValidatedPartialUpdates() throws Exception {
        UUID supplierId;
        UUID otherStoreId;
        try (var application = startApplication()) {
            var database = application.getBean(JdbcClient.class);
            var httpClient = createHttpClient(application);
            var creation = httpClient.perform(post(SUPPLIERS).contentType("application/json").content(CREATE_SUPPLIER))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value(201))
                    .andExpect(jsonPath("$.message").value("Supplier created successfully."))
                    .andExpect(jsonPath("$.data.name").value("Sunrise Dairy"))
                    .andExpect(jsonPath("$.data.contactName").value("Anita"))
                    .andExpect(jsonPath("$.data.version").value(0))
                    .andExpect(jsonPath("$.data.createdAt").isString())
                    .andExpect(jsonPath("$.data.updatedAt").isString()).andReturn();
            supplierId = UUID.fromString(application.getBean(ObjectMapper.class)
                    .readTree(creation.getResponse().getContentAsString()).get("data").get("id").asText());
            otherStoreId = database.sql("""
                    INSERT INTO store (name, timezone, currency)
                    VALUES ('Other supplier store', 'Asia/Kolkata', 'INR') RETURNING id
                    """).query(UUID.class).single();
            database.sql("INSERT INTO supplier (store_id, name) VALUES (?, 'Foreign Dairy')")
                    .param(otherStoreId).update();
        }
        try (var application = startApplication()) {
            var database = application.getBean(JdbcClient.class);
            var httpClient = createHttpClient(application);
            String supplierUrl = SUPPLIERS + "/" + supplierId;
            try {
                httpClient.perform(get(SUPPLIERS).param("q", "dAiRy"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(200))
                        .andExpect(jsonPath("$.data.totalElements").value(1))
                        .andExpect(jsonPath("$.data.items[0].id").value(supplierId.toString()));
                httpClient.perform(patch(supplierUrl).contentType("application/json")
                                .content("{\"active\":false,\"version\":0}"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false))
                        .andExpect(jsonPath("$.data.version").value(1))
                        .andExpect(jsonPath("$.data.email").value("anita@example.com"));
                httpClient.perform(patch(supplierUrl).contentType("application/json")
                                .content("{\"name\":\"Overwritten\",\"version\":0}"))
                        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("VERSION_CONFLICT"));
                httpClient.perform(patch(supplierUrl).contentType("application/json")
                                .content("{\"email\":null,\"contactName\":null,\"version\":1}"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.email").isEmpty())
                        .andExpect(jsonPath("$.data.contactName").isEmpty())
                        .andExpect(jsonPath("$.data.phone").value("+91 90000 00000"))
                        .andExpect(jsonPath("$.data.version").value(2));
                for (String invalidUpdate : new String[] {
                        "{\"version\":2,\"name\":null}", "{\"version\":2,\"name\":\" \"}",
                        "{\"version\":2,\"active\":null}", "{\"version\":2,\"email\":\"invalid\"}",
                        "{\"version\":2,\"storeId\":\"ignored\"}", "{\"name\":\"Missing version\"}",
                        "{\"version\":2.5,\"name\":\"Invalid version\"}",
                        "{\"version\":\"2\",\"name\":\"Invalid version type\"}"}) {
                    httpClient.perform(patch(supplierUrl).contentType("application/json").content(invalidUpdate))
                            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
                }
                UUID foreignSupplierId = database.sql("SELECT id FROM supplier WHERE store_id = ?")
                        .param(otherStoreId).query(UUID.class).single();
                httpClient.perform(patch(SUPPLIERS + "/" + foreignSupplierId)
                                .contentType("application/json").content("{\"active\":false,\"version\":0}"))
                        .andExpect(status().isNotFound());
                httpClient.perform(patch(SUPPLIERS + "/" + UUID.randomUUID())
                                .contentType("application/json").content("{\"active\":false,\"version\":0}"))
                        .andExpect(status().isNotFound());
                for (String invalidCreate : new String[] {
                        "{\"name\":\" \"}", "{\"name\":\"Dairy\",\"email\":\"invalid\"}",
                        "{\"name\":\"Dairy\",\"storeId\":\"ignored\"}"}) {
                    httpClient.perform(post(SUPPLIERS).contentType("application/json").content(invalidCreate))
                            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
                }
                // Duplicate names are allowed, and optional contact fields can be omitted.
                var duplicateName = httpClient.perform(post(SUPPLIERS).contentType("application/json")
                                .content("{\"name\":\"Sunrise Dairy\"}"))
                        .andExpect(status().isCreated()).andReturn();
                UUID duplicateId = UUID.fromString(application.getBean(ObjectMapper.class)
                        .readTree(duplicateName.getResponse().getContentAsString()).get("data").get("id").asText());
                try {
                    httpClient.perform(get(SUPPLIERS).param("page", "1").param("size", "1"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                            .andExpect(jsonPath("$.data.totalPages").value(2))
                            .andExpect(jsonPath("$.data.items.length()").value(1));
                    httpClient.perform(get(SUPPLIERS).param("size", "101"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.data.size").value(100));
                    httpClient.perform(get(SUPPLIERS).param("q", "%"))
                            .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
                    for (String[] parameter : new String[][] {
                            {"page", "-1"}, {"page", "2147483647"}, {"size", "0"},
                            {"sort", "storeId"}, {"q", "x".repeat(101)}}) {
                        httpClient.perform(get(SUPPLIERS).param(parameter[0], parameter[1]))
                                .andExpect(status().isBadRequest());
                    }
                } finally {
                    database.sql("DELETE FROM supplier WHERE id = ?").param(duplicateId).update();
                }
                assertThat(database.sql("SELECT version FROM supplier WHERE id = ?")
                        .param(supplierId).query(Long.class).single()).isEqualTo(2);
            } finally {
                database.sql("DELETE FROM supplier WHERE id = ? OR store_id = ?")
                        .params(supplierId, otherStoreId).update();
                database.sql("DELETE FROM store WHERE id = ?").param(otherStoreId).update();
            }
        }
    }
}
