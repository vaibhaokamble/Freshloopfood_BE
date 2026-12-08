package com.freshloop.purchasing.service;

import com.freshloop.FreshLoopApplication;
import com.freshloop.auth.service.AuthenticatedUser;
import com.freshloop.inventory.request.CreateReceiptRequest;
import com.freshloop.inventory.service.ReceivingService;
import com.freshloop.purchasing.request.CancelPurchaseOrderRequest;
import com.freshloop.purchasing.request.CreatePurchaseOrderRequest;
import com.freshloop.shared.error.ApiException;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FRESHLOOP_DB_URL", matches = "jdbc:postgresql://[^/]+/[A-Za-z0-9_-]*_test(?:\\?.*)?")
class PurchaseOrderCancellationPostgresIntegrationTest {
    record Fixture(UUID store, UUID actor, UUID product, UUID supplier) {
        AuthenticatedUser principal() { return new AuthenticatedUser(actor, store, "cancel-" + actor, "!test-only!", "ADMIN", true); }
    }

    @Test void upgradeCancellationRollbackAndConcurrentReceivingPreservePhysicalStock() throws Exception {
        String url = System.getenv("FRESHLOOP_DB_URL"), user = System.getenv("FRESHLOOP_DB_USER"), password = System.getenv("FRESHLOOP_DB_PASSWORD");
        // On a fresh test DB, insert an order in the V015 schema before applying V016.
        var baseline = Flyway.configure().dataSource(url, user, password).target("15").load();
        var current = baseline.info().current();
        if (current == null || current.getVersion().compareTo(org.flywaydb.core.api.MigrationVersion.fromVersion("15")) < 0)
            baseline.migrate();
        var db = JdbcClient.create(new DriverManagerDataSource(url, user, password));
        var fixture = fixture(db);
        UUID legacyOrder = UUID.randomUUID();
        db.sql("""
                INSERT INTO purchase_order(id,store_id,reference,product_id,supplier_id,product_name,sku,unit,supplier_name,
                    ordered_quantity,created_by,created_at) VALUES(?,?,'LEGACY-50',?,?,'Milk','MILK','packet','Supplier',50,?,now())
                """).params(legacyOrder, fixture.store(), fixture.product(), fixture.supplier(), fixture.actor()).update();
        try (var app = new SpringApplicationBuilder(FreshLoopApplication.class).run("--server.port=0", "--server.address=127.0.0.1")) {
            var orders = app.getBean(PurchaseOrderService.class);
            var receiving = app.getBean(ReceivingService.class);
            authenticate(fixture.principal());
            try {
                var original = orders.get(legacyOrder);
                assertThat(original.cancelledQuantity()).isZero(); assertThat(original.cancelledAt()).isNull();
                assertThat(original.remainingQuantity()).isEqualTo(50);
                LocalDate today = receiving.getReceivingContext().businessDate();
                var receipt = receipt(fixture, legacyOrder, "FIRST", 30, today);
                receiving.receiveStock("first-delivery", receipt);
                long version = orders.get(legacyOrder).version();
                long revision = db.sql("SELECT inventory_revision FROM store WHERE id=?").param(fixture.store()).query(Long.class).single();
                assertCode("VERSION_CONFLICT", () -> orders.cancel(legacyOrder, "stale", new CancelPurchaseOrderRequest("Stop", original.version())));
                // Force a database failure after setting cancellation fields, bypassing HTTP validation.
                assertThatThrownBy(() -> orders.cancel(legacyOrder, "rollback", new CancelPurchaseOrderRequest("x".repeat(501), version)))
                        .isInstanceOf(DataIntegrityViolationException.class);
                assertThat(orders.get(legacyOrder).cancelledAt()).isNull();
                assertThat(orders.get(legacyOrder).receivedQuantity()).isEqualTo(30);
                var request = new CancelPurchaseOrderRequest("  Supplier out of stock  ", version);
                var result = orders.cancel(legacyOrder, "cancel-remaining", request).order();
                assertThat(result.status()).isEqualTo("CANCELLED");
                assertThat(result.cancelledQuantity()).isEqualTo(20); assertThat(result.remainingQuantity()).isZero();
                assertThat(result.receivedQuantity()).isEqualTo(30); assertThat(result.orderedQuantity()).isEqualTo(50);
                assertThat(result.cancellationReason()).isEqualTo("Supplier out of stock");
                assertThat(result.cancelledBy()).isEqualTo(fixture.actor());
                assertThat(result.cancelledByLabel()).isEqualTo("cancel-" + fixture.actor());
                assertThat(result.cancelledAt()).isNotNull(); assertThat(result.version()).isGreaterThan(version);
                var replay = orders.cancel(legacyOrder, "cancel-remaining", request);
                assertThat(replay.replayed()).isTrue(); assertThat(replay.order()).isEqualTo(result);
                assertThat(receiving.receiveStock("first-delivery", receipt).replayed()).isTrue();
                assertCode("ORDER_CANCELLED", () -> receiving.receiveStock("after-cancel", receipt(fixture, legacyOrder, "LATE", 1, today)));
                assertCode("ORDER_CANCELLED", () -> orders.cancel(legacyOrder, "second-cancel", new CancelPurchaseOrderRequest("Changed", result.version())));
                assertThat(db.sql("SELECT inventory_revision FROM store WHERE id=?").param(fixture.store()).query(Long.class).single()).isEqualTo(revision);
                assertThat(db.sql("SELECT sum(available_quantity) FROM inventory_batch WHERE store_id=?").param(fixture.store()).query(Long.class).single()).isEqualTo(30);
                assertThat(db.sql("SELECT sum(delta) FROM stock_movement WHERE store_id=?").param(fixture.store()).query(Long.class).single()).isEqualTo(30);
                assertThat(db.sql("SELECT count(*) FROM audit_event WHERE entity_id=? AND action='CANCEL_PURCHASE_ORDER'").param(legacyOrder).query(Long.class).single()).isEqualTo(1);
                assertThat(db.sql("SELECT count(*) FROM idempotency_record WHERE resource_id=? AND operation='CANCEL_PURCHASE_ORDER'").param(legacyOrder).query(Long.class).single()).isEqualTo(1);
                assertThat(orders.list(0, 20, true).totalElements()).isZero();
                assertThat(orders.list(0, 20, false).items().getFirst().cancelledBy()).isEqualTo(fixture.actor());
                assertThatThrownBy(() -> db.sql("UPDATE purchase_order SET received_quantity=31 WHERE id=?").param(legacyOrder).update()).isInstanceOf(DataIntegrityViolationException.class);
                assertThatThrownBy(() -> db.sql("UPDATE purchase_order SET cancellation_reason=' ' WHERE id=?").param(legacyOrder).update()).isInstanceOf(DataIntegrityViolationException.class);

                var empty = orders.create("empty-order", new CreatePurchaseOrderRequest("EMPTY-10", fixture.product(), fixture.supplier(), 10L)).order();
                assertThat(orders.cancel(empty.id(), "cancel-empty", new CancelPurchaseOrderRequest("Not needed", empty.version())).order().cancelledQuantity()).isEqualTo(10);
                var full = orders.create("full-order", new CreatePurchaseOrderRequest("FULL-1", fixture.product(), fixture.supplier(), 1L)).order();
                receiving.receiveStock("full-delivery", receipt(fixture, full.id(), "FULL", 1, today));
                assertCode("ORDER_FULLY_RECEIVED", () -> orders.cancel(full.id(), "cancel-full", new CancelPurchaseOrderRequest("Stop", orders.get(full.id()).version())));

                var foreign = fixture(db);
                authenticate(foreign.principal());
                assertCode("NOT_FOUND", () -> orders.cancel(legacyOrder, "foreign", new CancelPurchaseOrderRequest("Stop", result.version())));
                authenticate(fixture.principal());
                var race = orders.create("race-order", new CreatePurchaseOrderRequest("RACE-5", fixture.product(), fixture.supplier(), 5L)).order();
                UUID secondActor = UUID.randomUUID();
                db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role,active) VALUES(?,?,?,'!test-only!','MANAGER',true)")
                        .params(secondActor, fixture.store(), "receiver-" + secondActor).update();
                var receiver = new AuthenticatedUser(secondActor, fixture.store(), "receiver-" + secondActor, "!test-only!", "MANAGER", true);
                var start = new CountDownLatch(1);
                try (var executor = Executors.newFixedThreadPool(2)) {
                    var cancellation = executor.submit(() -> race(start, fixture.principal(), () -> orders.cancel(race.id(), "race-cancel", new CancelPurchaseOrderRequest("Stop", race.version()))));
                    var delivery = executor.submit(() -> race(start, receiver, () -> receiving.receiveStock("race-delivery", receipt(fixture, race.id(), "RACE", 3, today))));
                    start.countDown();
                    String cancellationResult = cancellation.get(20, TimeUnit.SECONDS), deliveryResult = delivery.get(20, TimeUnit.SECONDS);
                    if (cancellationResult.equals("SAVED")) {
                        assertThat(deliveryResult).isEqualTo("ORDER_CANCELLED");
                        assertThat(orders.get(race.id()).cancelledQuantity()).isEqualTo(5);
                    } else {
                        assertThat(cancellationResult).isEqualTo("VERSION_CONFLICT"); assertThat(deliveryResult).isEqualTo("SAVED");
                        var latest = orders.get(race.id());
                        assertThat(latest.receivedQuantity()).isEqualTo(3);
                        assertThat(orders.cancel(race.id(), "reviewed-cancel", new CancelPurchaseOrderRequest("Stop", latest.version())).order().cancelledQuantity()).isEqualTo(2);
                    }
                }
                var closed = orders.get(race.id());
                assertThat(closed.receivedQuantity() + closed.cancelledQuantity()).isEqualTo(5);
                assertThat(closed.status()).isEqualTo("CANCELLED"); assertThat(closed.remainingQuantity()).isZero();
            } finally { SecurityContextHolder.clearContext(); }
        }
    }

    private Fixture fixture(JdbcClient db) {
        var fixture = new Fixture(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        db.sql("INSERT INTO store(id,name,timezone,currency) VALUES(?,'Cancellation test','Asia/Kolkata','INR')").param(fixture.store()).update();
        db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role,active) VALUES(?,?,?,'!test-only!','ADMIN',true)")
                .params(fixture.actor(), fixture.store(), "cancel-" + fixture.actor()).update();
        db.sql("INSERT INTO product(id,store_id,sku,name,unit,selling_price) VALUES(?,?,'MILK','Milk','packet',30)").params(fixture.product(), fixture.store()).update();
        db.sql("INSERT INTO supplier(id,store_id,name) VALUES(?,?,'Supplier')").params(fixture.supplier(), fixture.store()).update();
        return fixture;
    }
    private CreateReceiptRequest receipt(Fixture fixture, UUID order, String batch, long quantity, LocalDate today) {
        return new CreateReceiptRequest(fixture.product(), fixture.supplier(), batch, quantity, "22.00", today, today.plusDays(7), order);
    }
    private void authenticate(AuthenticatedUser user) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
    }
    private String race(CountDownLatch start, AuthenticatedUser user, Runnable action) throws Exception {
        start.await(); authenticate(user);
        try { action.run(); return "SAVED"; }
        catch (ApiException e) { return e.getCode(); }
        finally { SecurityContextHolder.clearContext(); }
    }
    private void assertCode(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
