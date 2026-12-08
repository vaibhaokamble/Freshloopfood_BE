package com.freshloop.purchasing.service;

import com.freshloop.FreshLoopApplication;
import com.freshloop.auth.service.AuthenticatedUser;
import com.freshloop.inventory.request.CreateReceiptRequest;
import com.freshloop.inventory.request.CreateStockCountRequest;
import com.freshloop.inventory.service.ReceivingService;
import com.freshloop.inventory.service.StockCountService;
import com.freshloop.purchasing.request.CancelPurchaseOrderRequest;
import com.freshloop.purchasing.request.CreatePurchaseOrderRequest;
import com.freshloop.shared.error.ApiException;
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
class PurchaseOrderHistoryPostgresIntegrationTest {
    @Test void historyPaginatesOriginalReceiptsAndRetainsBatchesAfterStockChangesAndCancellation() {
        try (var app = new SpringApplicationBuilder(FreshLoopApplication.class).run("--server.port=0", "--server.address=127.0.0.1")) {
            var db = app.getBean(JdbcClient.class);
            UUID store = UUID.randomUUID(), actor = UUID.randomUUID(), product = UUID.randomUUID(), supplier = UUID.randomUUID();
            db.sql("INSERT INTO store(id,name,timezone,currency) VALUES(?,'History test','Asia/Kolkata','INR')").param(store).update();
            db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role,active) VALUES(?,?,?,'!test-only!','ADMIN',true)")
                    .params(actor, store, "history-" + actor).update();
            db.sql("INSERT INTO product(id,store_id,sku,name,unit,selling_price) VALUES(?,?,'HISTORY-MILK','Milk','packet',30)").params(product, store).update();
            db.sql("INSERT INTO supplier(id,store_id,name) VALUES(?,?,'History supplier')").params(supplier, store).update();
            var user = new AuthenticatedUser(actor, store, "history-" + actor, "!test-only!", "ADMIN", true);
            authenticate(user);
            try {
                var orders = app.getBean(PurchaseOrderService.class);
                var history = app.getBean(PurchaseOrderHistoryService.class);
                var receiving = app.getBean(ReceivingService.class);
                LocalDate today = receiving.getReceivingContext().businessDate();
                var order = orders.create("history-order", new CreatePurchaseOrderRequest("HISTORY-50", product, supplier, 50L)).order();
                assertThat(history.get(order.id(), 0, 5).items()).isEmpty();
                assertThat(history.get(order.id(), 0, 5).order().remainingQuantity()).isEqualTo(50);
                var firstRequest = new CreateReceiptRequest(product, supplier, "HISTORY-FIRST", 30L, "22.10", today.minusDays(1), today.plusDays(7), order.id());
                var first = receiving.receiveStock("history-first", firstRequest).receiptResponse();
                assertThat(receiving.receiveStock("history-first", firstRequest).replayed()).isTrue();
                var second = receiving.receiveStock("history-second", new CreateReceiptRequest(product, supplier, "HISTORY-SECOND", 20L, "0.00", today, today.plusDays(8), order.id())).receiptResponse();
                // Direct receipts and receipts on another order must never appear in this history.
                receiving.receiveStock("unlinked", new CreateReceiptRequest(product, supplier, "UNLINKED", 1L, "1.00", today, today.plusDays(7)));
                var other = orders.create("other-order", new CreatePurchaseOrderRequest("OTHER-50", product, supplier, 50L)).order();
                receiving.receiveStock("other-delivery", new CreateReceiptRequest(product, supplier, "OTHER-BATCH", 30L, "20.00", today, today.plusDays(7), other.id()));
                var page = history.get(order.id(), 0, 1);
                assertThat(page.totalElements()).isEqualTo(2); assertThat(page.totalPages()).isEqualTo(2);
                assertThat(page.order().orderedQuantity()).isEqualTo(50); assertThat(page.order().receivedQuantity()).isEqualTo(50);
                assertThat(page.order().remainingQuantity()).isZero(); assertThat(page.order().status()).isEqualTo("RECEIVED");
                var free = page.items().getFirst();
                assertThat(free.receiptId()).isEqualTo(UUID.fromString(second.receiptId()));
                assertThat(free.batchId()).isEqualTo(UUID.fromString(second.batchId()));
                assertThat(free.quantity()).isEqualTo(20); assertThat(free.unitCost()).isEqualTo("0.00"); assertThat(free.totalCost()).isEqualTo("0.00");
                assertThat(free.receivedOn()).isEqualTo(today); assertThat(free.expiresOn()).isEqualTo(today.plusDays(8));
                assertThat(free.actorLabel()).isEqualTo("history-" + actor); assertThat(free.createdAt()).isNotNull();
                var older = history.get(order.id(), 1, 1).items().getFirst();
                assertThat(older.receiptId()).isEqualTo(UUID.fromString(first.receiptId()));
                assertThat(older.batchId()).isEqualTo(UUID.fromString(first.batchId()));
                assertThat(older.quantity()).isEqualTo(30); assertThat(older.unitCost()).isEqualTo("22.10"); assertThat(older.totalCost()).isEqualTo("663.00");
                var counts = app.getBean(StockCountService.class);
                counts.reconcile(UUID.fromString(first.batchId()), "history-count-first", new CreateStockCountRequest(5L, "Shelf count", 0L));
                counts.reconcile(UUID.fromString(second.batchId()), "history-count-empty", new CreateStockCountRequest(0L, "Shelf empty", 0L));
                var afterCount = history.get(order.id(), 0, 10);
                assertThat(afterCount.items()).extracting(item -> item.quantity()).containsExactly(20L, 30L);
                assertThat(afterCount.order().receivedQuantity()).isEqualTo(50);
                assertThat(afterCount.totalElements()).isEqualTo(2);
                var cancelled = orders.cancel(other.id(), "history-cancel", new CancelPurchaseOrderRequest("Supplier cannot deliver the rest", orders.get(other.id()).version())).order();
                var cancelledHistory = history.get(other.id(), 0, 5);
                assertThat(cancelledHistory.order()).isEqualTo(cancelled);
                assertThat(cancelledHistory.order().cancelledQuantity()).isEqualTo(20); assertThat(cancelledHistory.order().receivedQuantity()).isEqualTo(30);
                assertThat(cancelledHistory.items()).hasSize(1); assertThat(cancelledHistory.items().getFirst().batchCode()).isEqualTo("OTHER-BATCH");
                assertThat(history.get(order.id(), 10, 5).items()).isEmpty();
                authenticate(new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(), "foreign-store", "!test-only!", "ADMIN", true));
                assertThatThrownBy(() -> history.get(order.id(), 0, 5)).isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NOT_FOUND"));
            } finally { SecurityContextHolder.clearContext(); }
        }
    }

    private void authenticate(AuthenticatedUser user) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
    }
}
