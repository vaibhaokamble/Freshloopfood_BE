package com.freshloop.catalog;

import com.freshloop.FreshLoopApplication;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.*;

class ProductPersistenceTests {
    private ConfigurableApplicationContext startBackend() {
        return new SpringApplicationBuilder(FreshLoopApplication.class)
                .web(WebApplicationType.NONE).run();
    }

    @Test
    void committedProductSurvivesRestart() {
        long storeId;
        long productId;
        try (var first = startBackend()) {
            var sql = first.getBean(JdbcTemplate.class);
            storeId = sql.queryForObject("""
                    INSERT INTO store (name, timezone, currency)
                    VALUES ('Catalog test', 'Asia/Kolkata', 'INR') RETURNING id
                    """, Long.class);
            var products = first.getBean(ProductRepository.class);
            var milk = new Product(storeId, "milk-500", "Milk 500 ml", "packet", new BigDecimal("30.00"));
            productId = products.save(milk).getId();
        }

        try (var second = startBackend()) {
            var products = second.getBean(ProductRepository.class);
            var sql = second.getBean(JdbcTemplate.class);
            try {
                var saved = products.findByStoreIdAndId(storeId, productId).orElseThrow();
                assertThat(saved.getSku()).isEqualTo("MILK-500");
                assertThat(saved.getName()).isEqualTo("Milk 500 ml");
                assertThat(saved.getUnit()).isEqualTo("packet");
                assertThat(saved.getSellingPrice()).isEqualByComparingTo("30.00");
                assertThat(saved.isActive()).isTrue();
                assertThat(products.findByStoreIdAndId(-1, productId)).isEmpty();
                assertThatThrownBy(() -> products.save(new Product(storeId, "Milk-500",
                        "Duplicate", "packet", BigDecimal.ONE)))
                        .isInstanceOf(DataIntegrityViolationException.class);
            } finally {
                sql.update("DELETE FROM product WHERE store_id = ?", storeId);
                sql.update("DELETE FROM store WHERE id = ?", storeId);
            }
        }
    }
}
