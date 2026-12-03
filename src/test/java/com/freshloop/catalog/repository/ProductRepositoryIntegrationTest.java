package com.freshloop.catalog.repository;

import com.freshloop.FreshLoopApplication;
import com.freshloop.catalog.entity.Product;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductRepositoryIntegrationTest {
    private ConfigurableApplicationContext startApplicationContext() {
        return new SpringApplicationBuilder(FreshLoopApplication.class)
                .web(WebApplicationType.NONE).run();
    }

    @Test
    void committedProductSurvivesRestart() {
        long storeId;
        long productId;
        try (var initialApplicationContext = startApplicationContext()) {
            var jdbcTemplate = initialApplicationContext.getBean(JdbcTemplate.class);
            storeId = jdbcTemplate.queryForObject("""
                    INSERT INTO store (name, timezone, currency)
                    VALUES ('Catalog test', 'Asia/Kolkata', 'INR') RETURNING id
                    """, Long.class);
            var productRepository = initialApplicationContext.getBean(ProductRepository.class);
            var milkProduct = new Product(storeId, "milk-500", "Milk 500 ml", "packet", new BigDecimal("30.00"));
            productId = productRepository.save(milkProduct).getId();
        }

        try (var restartedApplicationContext = startApplicationContext()) {
            var productRepository = restartedApplicationContext.getBean(ProductRepository.class);
            var jdbcTemplate = restartedApplicationContext.getBean(JdbcTemplate.class);
            try {
                var persistedProduct = productRepository.findByStoreIdAndId(storeId, productId).orElseThrow();
                assertThat(persistedProduct.getStockKeepingUnit()).isEqualTo("MILK-500");
                assertThat(persistedProduct.getName()).isEqualTo("Milk 500 ml");
                assertThat(persistedProduct.getUnit()).isEqualTo("packet");
                assertThat(persistedProduct.getSellingPrice()).isEqualByComparingTo("30.00");
                assertThat(persistedProduct.isActive()).isTrue();
                assertThat(productRepository.findByStoreIdAndId(-1, productId)).isEmpty();
                assertThatThrownBy(() -> productRepository.save(new Product(storeId, "Milk-500",
                        "Duplicate", "packet", BigDecimal.ONE)))
                        .isInstanceOf(DataIntegrityViolationException.class);
            } finally {
                jdbcTemplate.update("DELETE FROM product WHERE store_id = ?", storeId);
                jdbcTemplate.update("DELETE FROM store WHERE id = ?", storeId);
            }
        }
    }
}
