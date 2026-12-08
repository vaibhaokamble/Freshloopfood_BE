package com.freshloop.inventory.service;

import com.freshloop.FreshLoopApplication;
import com.freshloop.auth.service.AuthenticatedUser;
import com.freshloop.inventory.request.CreateReceiptRequest;
import com.freshloop.inventory.request.CreateStockCountRequest;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FRESHLOOP_DB_URL", matches = "jdbc:postgresql://[^/]+/[A-Za-z0-9_-]*_test(?:\\?.*)?")
class StockCountPostgresIntegrationTest {
    @Test void migrationsLedgerReplayAndRollbackWorkAgainstPostgres() {
        try (var application = new SpringApplicationBuilder(FreshLoopApplication.class).run("--server.port=0", "--server.address=127.0.0.1")) {
            var db = application.getBean(JdbcClient.class);
            // V014 must replace only the old quantity bound, retaining the expiry rule.
            assertThat(db.sql("SELECT count(*) FROM pg_constraint WHERE conrelid='inventory_batch'::regclass AND conname='inventory_batch_check1'")
                    .query(Long.class).single()).isZero();
            assertThat(db.sql("SELECT count(*) FROM pg_constraint WHERE conrelid='inventory_batch'::regclass AND conname IN ('inventory_batch_check', 'batch_physical_quantity_range')")
                    .query(Long.class).single()).isEqualTo(2);
            UUID store = UUID.randomUUID(), actor = UUID.randomUUID(), product = UUID.randomUUID(), supplier = UUID.randomUUID();
            db.sql("INSERT INTO store(id,name,timezone,currency) VALUES(?, 'Stock count test', 'Asia/Kolkata', 'INR')").param(store).update();
            db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role,active) VALUES(?,?,?,'!test-only!','ADMIN',true)")
                    .params(actor, store, "count-" + actor).update();
            db.sql("INSERT INTO product(id,store_id,sku,name,unit,selling_price) VALUES(?,?,'COUNT-MILK','Count milk','packet',30.00)")
                    .params(product, store).update();
            db.sql("INSERT INTO supplier(id,store_id,name) VALUES(?,?,'Count supplier')").params(supplier, store).update();
            var user = new AuthenticatedUser(actor, store, "count-" + actor, "!test-only!", "ADMIN", true);
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
            try {
                var receiving = application.getBean(ReceivingService.class);
                LocalDate today = receiving.getReceivingContext().businessDate();
                var receipt = receiving.receiveStock(UUID.randomUUID().toString(), new CreateReceiptRequest(product, supplier,
                        "COUNT-BATCH", 60L, "22.00", today, today.plusDays(7))).receiptResponse();
                UUID batch = UUID.fromString(receipt.batchId());
                var service = application.getBean(StockCountService.class);
                String key = UUID.randomUUID().toString();
                var request = new CreateStockCountRequest(50L, "Shelf count", version(db, batch));
                var first = service.reconcile(batch, key, request);
                assertThat(first.count().delta()).isEqualTo(-10);
                assertThat(balance(db, batch)).isEqualTo(50);
                service.reconcile(batch, UUID.randomUUID().toString(), new CreateStockCountRequest(70L, "Extra stock found", version(db, batch)));
                var replay = service.reconcile(batch, key, request);
                assertThat(replay.replayed()).isTrue();
                assertThat(replay.count()).isEqualTo(first.count());
                assertThat(balance(db, batch)).isEqualTo(70);
                assertThat(db.sql("SELECT received_quantity FROM inventory_batch WHERE id=?").param(batch).query(Long.class).single()).isEqualTo(60);
                assertThat(db.sql("SELECT coalesce(sum(delta),0) FROM stock_movement WHERE batch_id=?").param(batch).query(Long.class).single()).isEqualTo(70);
                long revision = db.sql("SELECT inventory_revision FROM store WHERE id=?").param(store).query(Long.class).single();
                service.reconcile(batch, UUID.randomUUID().toString(), new CreateStockCountRequest(70L, "Count confirmed", version(db, batch)));
                assertThat(db.sql("SELECT inventory_revision FROM store WHERE id=?").param(store).query(Long.class).single()).isEqualTo(revision);

                // Bypass HTTP validation to force a DB failure after the batch update, testing real rollback.
                assertThatThrownBy(() -> service.reconcile(batch, UUID.randomUUID().toString(),
                        new CreateStockCountRequest(20L, "x".repeat(501), version(db, batch))))
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                assertThat(balance(db, batch)).isEqualTo(70);
                assertThat(db.sql("SELECT count(*) FROM stock_count WHERE batch_id=?").param(batch).query(Long.class).single()).isEqualTo(3);
                assertThat(db.sql("SELECT coalesce(sum(delta),0) FROM stock_movement WHERE batch_id=?").param(batch).query(Long.class).single()).isEqualTo(70);
                service.reconcile(batch, UUID.randomUUID().toString(), new CreateStockCountRequest(0L, "Empty shelf", version(db, batch)));
                assertThat(balance(db, batch)).isZero();
                assertThatThrownBy(() -> db.sql("UPDATE inventory_batch SET available_quantity=-1 WHERE id=?").param(batch).update())
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                assertThatThrownBy(() -> db.sql("UPDATE inventory_batch SET available_quantity=1000001 WHERE id=?").param(batch).update())
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                assertThatThrownBy(() -> db.sql("UPDATE inventory_batch SET expires_on=received_on WHERE id=?").param(batch).update())
                        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
                assertThat(balance(db, batch)).isZero();
            } finally { SecurityContextHolder.clearContext(); }
        }
    }

    private long balance(JdbcClient db, UUID batch) {
        return db.sql("SELECT available_quantity FROM inventory_batch WHERE id=?").param(batch).query(Long.class).single();
    }
    private long version(JdbcClient db, UUID batch) {
        return db.sql("SELECT version FROM inventory_batch WHERE id=?").param(batch).query(Long.class).single();
    }
}
