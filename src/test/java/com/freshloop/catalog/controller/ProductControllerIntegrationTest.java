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
        return MockMvcBuilders.webAppContextSetup(context).build();
    }

    private UUID createStore(JdbcClient database) {
        return database.sql("""
                INSERT INTO store (name, timezone, currency)
                VALUES ('Product HTTP test', 'Asia/Kolkata', 'INR') RETURNING id
                """).query(UUID.class).single();
    }

    @Test
    void productRoutesWorkWithoutAuthenticationAndPersistAcrossRestart() throws Exception {
        UUID storeId;
        UUID otherStoreId;
        String location;
        try (var application = startApplication()) {
            var database = application.getBean(JdbcClient.class);
            storeId = database.sql("SELECT id FROM store ORDER BY created_at, id LIMIT 1").query(UUID.class).single();
            otherStoreId = createStore(database);
            var http = http(application);
            location = http.perform(post(PRODUCTS)
                            .contentType("application/json").content(MILK))
                    .andExpect(status().isCreated()).andExpect(header().exists("Location"))
                    .andExpect(jsonPath("$.status").value(201))
                    .andExpect(jsonPath("$.message").value("Product created successfully."))
                    .andExpect(jsonPath("$.data.id").isString()).andExpect(jsonPath("$.data.sku").value("MILK-500"))
                    .andExpect(jsonPath("$.data.createdAt").isString()).andExpect(jsonPath("$.data.updatedAt").isString())
                    .andReturn().getResponse().getHeader("Location");
        }
        try (var application = startApplication()) {
            var http = http(application);
            var database = application.getBean(JdbcClient.class);
            try {
                http.perform(get(location)).andExpect(status().isOk())
                        .andExpect(jsonPath("$.status").value(200))
                        .andExpect(jsonPath("$.message").value("Product retrieved successfully."))
                        .andExpect(jsonPath("$.data.name").value("Milk 500 ml"))
                        .andExpect(jsonPath("$.data.sellingPrice").value("30.00"));
                for (String invalid : new String[]{MILK.replace("30.00", "0.00"),
                        MILK.replace("\"30.00\"", "30.00"),
                        MILK.replace("packet", " "), MILK.replace("milk-500", "x".repeat(41)),
                        MILK.replace("}", ",\"storeId\":1}")}) {
                    http.perform(post(PRODUCTS)
                                    .contentType("application/json").content(invalid))
                            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
                }
                http.perform(post(PRODUCTS)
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
                http.perform(get(PRODUCTS))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(3))
                        .andExpect(jsonPath("$.data.size").value(20)).andExpect(jsonPath("$.data.items[0].sku").value("BREAD"));
                http.perform(get(PRODUCTS).param("q", "mIlK"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2));
                http.perform(get(PRODUCTS).param("q", "MILK-500"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
                http.perform(get(PRODUCTS).param("active", "false"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.items[0].sku").value("MILK-1000"));
                http.perform(get(PRODUCTS).param("active", "true").param("q", "milk"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
                http.perform(get(PRODUCTS).param("page", "1").param("size", "1").param("sort", "sku"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.page").value(1))
                        .andExpect(jsonPath("$.data.totalPages").value(3)).andExpect(jsonPath("$.data.items[0].sku").value("MILK-1000"));
                http.perform(get(PRODUCTS).param("page", "9"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());
                http.perform(get(PRODUCTS).param("size", "101"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.size").value(100));
                http.perform(get(PRODUCTS).param("q", "%"))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.items").isEmpty());

                for (String[] invalidParameter : new String[][] {
                        {"page", "-1"}, {"page", "2147483647"}, {"size", "0"}, {"size", "abc"}, {"q", "x".repeat(101)},
                        {"sort", "storeId"}, {"active", "invalid"}}) {
                    http.perform(get(PRODUCTS).param(invalidParameter[0], invalidParameter[1]))
                            .andExpect(status().isBadRequest())
                            .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
                }
            } finally {
                database.sql("DELETE FROM product WHERE store_id IN (?, ?)").params(storeId, otherStoreId).update();

                database.sql("DELETE FROM store WHERE id = ?").param(otherStoreId).update();
            }
        }
    }
}
