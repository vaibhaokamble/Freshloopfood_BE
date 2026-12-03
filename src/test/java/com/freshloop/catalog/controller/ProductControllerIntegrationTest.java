package com.freshloop.catalog.controller;

import com.freshloop.FreshLoopApplication;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.ConfigurableWebApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ProductControllerIntegrationTest {
    private static final String PRODUCTS = "/api/v1/products";
    private static final String MILK = """
            {"sku":"milk-500","name":"Milk 500 ml","unit":"packet","sellingPrice":"30.00"}
            """;

    private ConfigurableWebApplicationContext startApplication() {
        return (ConfigurableWebApplicationContext) new SpringApplicationBuilder(FreshLoopApplication.class)
                .run("--server.port=0", "--server.address=127.0.0.1");
    }

    private MockMvc http(ConfigurableWebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    private long createStore(JdbcClient database) {
        return database.sql("""
                INSERT INTO store (name, timezone, currency)
                VALUES ('Product HTTP test', 'Asia/Kolkata', 'INR') RETURNING id
                """).query(Long.class).single();
    }

    private void createAccount(JdbcClient database, long storeId, String username, String role) {
        database.sql("INSERT INTO app_user (store_id, username, password_hash, role) VALUES (?, ?, ?, ?)")
                .params(storeId, username, "unused-test-account", role).update();
    }

    @Test
    void productRoutesEnforceStoreOwnershipAndPersistAcrossRestart() throws Exception {
        String suffix = UUID.randomUUID().toString();
        String administrator = "administrator-" + suffix;
        String clerk = "clerk-" + suffix;
        String otherAdministrator = "other-" + suffix;
        long storeId;
        long otherStoreId;
        String location;
        try (var application = startApplication()) {
            var database = application.getBean(JdbcClient.class);
            storeId = createStore(database);
            otherStoreId = createStore(database);
            createAccount(database, storeId, administrator, "ADMIN");
            createAccount(database, storeId, clerk, "CLERK");
            createAccount(database, otherStoreId, otherAdministrator, "ADMIN");
            var http = http(application);
            location = http.perform(post(PRODUCTS).with(user(administrator)).with(csrf())
                            .contentType("application/json").content(MILK))
                    .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                    .andExpect(jsonPath("$.id").isString()).andExpect(jsonPath("$.sku").value("MILK-500"))
                    .andExpect(jsonPath("$.createdAt").isString()).andExpect(jsonPath("$.updatedAt").isString())
                    .andReturn().getResponse().getHeader("Location");
        }
        try (var application = startApplication()) {
            var http = http(application);
            var database = application.getBean(JdbcClient.class);
            try {
                http.perform(get(location).with(user(clerk))).andExpect(status().isOk())
                        .andExpect(jsonPath("$.name").value("Milk 500 ml"))
                        .andExpect(jsonPath("$.sellingPrice").value("30.00"));
                http.perform(get(location)).andExpect(status().isUnauthorized());
                http.perform(get(location).with(user(otherAdministrator))).andExpect(status().isNotFound())
                        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
                http.perform(get(PRODUCTS + "/0").with(user(administrator))).andExpect(status().isNotFound());
                http.perform(post(PRODUCTS).with(user(administrator)).contentType("application/json").content(MILK))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
                http.perform(post(PRODUCTS).with(user(clerk)).with(csrf()).contentType("application/json").content(MILK))
                        .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
                for (String invalid : new String[]{MILK.replace("30.00", "0.00"),
                        MILK.replace("\"30.00\"", "30.00"),
                        MILK.replace("packet", " "), MILK.replace("milk-500", "x".repeat(41)),
                        MILK.replace("}", ",\"storeId\":1}")}) {
                    http.perform(post(PRODUCTS).with(user(administrator)).with(csrf())
                                    .contentType("application/json").content(invalid))
                            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
                }
                http.perform(post(PRODUCTS).with(user(administrator)).with(csrf())
                                .contentType("application/json").content(MILK.replace("milk-500", "MILK-500")))
                        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DUPLICATE_SKU"));
                assertThat(database.sql("SELECT count(*) FROM product WHERE store_id = ?")
                        .param(storeId).query(Long.class).single()).isEqualTo(1);
                database.sql("""
                        INSERT INTO product (store_id, sku, name, unit, selling_price, active)
                        VALUES (?, 'BREAD', 'Bakery loaf', 'loaf', 40, true),
                               (?, 'MILK-1000', 'Milk 1 litre', 'packet', 60, false),
                               (?, 'FOREIGN', 'Milk from another store', 'packet', 20, true)
                        """).params(storeId, storeId, otherStoreId).update();
                http.perform(get(PRODUCTS).with(user(clerk)))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3))
                        .andExpect(jsonPath("$.size").value(20)).andExpect(jsonPath("$.items[0].sku").value("BREAD"));
                http.perform(get(PRODUCTS).with(user(clerk)).param("q", "mIlK"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2));
                http.perform(get(PRODUCTS).with(user(clerk)).param("q", "MILK-500"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
                http.perform(get(PRODUCTS).with(user(clerk)).param("active", "false"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].sku").value("MILK-1000"));
                http.perform(get(PRODUCTS).with(user(clerk)).param("active", "true").param("q", "milk"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
                http.perform(get(PRODUCTS).with(user(clerk)).param("page", "1").param("size", "1").param("sort", "sku"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.page").value(1))
                        .andExpect(jsonPath("$.totalPages").value(3)).andExpect(jsonPath("$.items[0].sku").value("MILK-1000"));
                http.perform(get(PRODUCTS).with(user(clerk)).param("page", "9"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
                http.perform(get(PRODUCTS).with(user(clerk)).param("size", "101"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.size").value(100));
                http.perform(get(PRODUCTS).with(user(clerk)).param("q", "%"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
                http.perform(get(PRODUCTS)).andExpect(status().isUnauthorized());
                for (String[] invalidParameter : new String[][] {
                        {"page", "-1"}, {"page", "2147483647"}, {"size", "0"}, {"size", "abc"}, {"q", "x".repeat(101)},
                        {"sort", "storeId"}, {"active", "invalid"}}) {
                    http.perform(get(PRODUCTS).with(user(clerk)).param(invalidParameter[0], invalidParameter[1]))
                            .andExpect(status().isBadRequest())
                            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
                }
            } finally {
                database.sql("DELETE FROM product WHERE store_id IN (?, ?)").params(storeId, otherStoreId).update();
                database.sql("DELETE FROM app_user WHERE store_id IN (?, ?)").params(storeId, otherStoreId).update();
                database.sql("DELETE FROM store WHERE id IN (?, ?)").params(storeId, otherStoreId).update();
            }
        }
    }
}
