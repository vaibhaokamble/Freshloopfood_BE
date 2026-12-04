package com.freshloop.catalog.repository;

import java.sql.DriverManager;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UuidMigrationIntegrationTest {
    @Test
    void existingRowsKeepTheirStoreRelationships() throws Exception {
        String url = System.getenv("FRESHLOOP_DB_URL");
        String username = System.getenv("FRESHLOOP_DB_USER");
        String password = System.getenv("FRESHLOOP_DB_PASSWORD");
        String schema = "migration_" + UUID.randomUUID().toString().replace("-", "");
        Flyway.configure().dataSource(url, username, password).schemas(schema).defaultSchema(schema)
                .target("2").load().migrate();
        try (var connection = DriverManager.getConnection(url, username, password)) {
            connection.setSchema(schema);
            try (var statement = connection.createStatement()) {
                statement.executeUpdate("""
                        INSERT INTO product (store_id, sku, name, unit, selling_price)
                        SELECT id, 'LEGACY', 'Existing milk', 'packet', 30 FROM store
                        """);
                statement.executeUpdate("""
                        INSERT INTO app_user (store_id, username, password_hash, role)
                        SELECT id, 'legacy', 'test-hash', 'ADMIN' FROM store
                        """);
                statement.executeUpdate("""
                        INSERT INTO supplier (store_id, name)
                        SELECT id, 'Existing supplier' FROM store
                        """);
            }
            Flyway.configure().dataSource(url, username, password).schemas(schema).defaultSchema(schema)
                    .load().migrate();
            try (var statement = connection.createStatement();
                    var rows = statement.executeQuery("""
                            SELECT product.id, store.id, app_user.id, supplier.id, product.name
                            FROM store JOIN product ON product.store_id = store.id
                            JOIN app_user ON app_user.store_id = store.id
                            JOIN supplier ON supplier.store_id = store.id
                            WHERE app_user.username = 'legacy'
                            """)) {
                assertThat(rows.next()).isTrue();
                for (int column = 1; column <= 4; column++) {
                    assertThat(rows.getObject(column)).isInstanceOf(UUID.class);
                }
                assertThat(rows.getString(5)).isEqualTo("Existing milk");
                assertThat(rows.next()).isFalse();
            } finally {
                try (var statement = connection.createStatement()) {
                    statement.execute("DROP SCHEMA " + schema + " CASCADE");
                }
            }
        }
    }
}
