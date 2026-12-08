package com.freshloop.purchasing.service;

import com.freshloop.FreshLoopApplication;
import com.freshloop.auth.service.AuthenticatedUser;
import com.freshloop.inventory.request.CreateReceiptRequest;
import com.freshloop.inventory.service.ReceivingService;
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
import tools.jackson.databind.ObjectMapper;
import static org.assertj.core.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "FRESHLOOP_DB_URL", matches = "jdbc:postgresql://[^/]+/[A-Za-z0-9_-]*_test(?:\\?.*)?")
class PurchaseOrderPostgresIntegrationTest {
    @Test void partialDeliveriesCannotExceedOrdersAndRetriesDoNotAddStockTwice() throws Exception {
        try (var app = new SpringApplicationBuilder(FreshLoopApplication.class).run("--server.port=0", "--server.address=127.0.0.1")) {
            var db = app.getBean(JdbcClient.class);
            UUID store = UUID.randomUUID(), actor = UUID.randomUUID(), product = UUID.randomUUID(), supplier = UUID.randomUUID();
            db.sql("INSERT INTO store(id,name,timezone,currency) VALUES(?,'Order test','Asia/Kolkata','INR')").param(store).update();
            db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role,active) VALUES(?,?,?,'!test-only!','ADMIN',true)")
                    .params(actor, store, "buyer-" + actor).update();
            db.sql("INSERT INTO product(id,store_id,sku,name,unit,selling_price) VALUES(?,?,'PO-MILK','Milk','packet',30.00)").params(product, store).update();
            db.sql("INSERT INTO supplier(id,store_id,name) VALUES(?,?,'Order supplier')").params(supplier, store).update();
            var principal = new AuthenticatedUser(actor, store, "buyer-" + actor, "!test-only!", "ADMIN", true);
            SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
            try {
                var orders = app.getBean(PurchaseOrderService.class);
                var receiving = app.getBean(ReceivingService.class);
                var request = new CreatePurchaseOrderRequest(" po-50 ", product, supplier, 50L);
                String key = UUID.randomUUID().toString();
                var created = orders.create(key, request);
                UUID order = created.order().id();
                assertThat(created.order().reference()).isEqualTo("PO-50");
                assertThat(created.order().remainingQuantity()).isEqualTo(50);
                assertThat(orders.create(key, request).replayed()).isTrue();
                assertThatThrownBy(() -> orders.create(key, new CreatePurchaseOrderRequest("PO-50", product, supplier, 60L)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("IDEMPOTENCY_CONFLICT"));
                assertThatThrownBy(() -> orders.create(UUID.randomUUID().toString(), request))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_ORDER_REFERENCE"));
                LocalDate today = receiving.getReceivingContext().businessDate();
                db.sql("UPDATE product SET unit='kg' WHERE id=?").param(product).update();
                assertThatThrownBy(() -> receiving.receiveStock("changed-unit", receipt(product, supplier, order, "WRONG-UNIT", 1, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ORDER_UNIT_CHANGED"));
                assertThat(orders.get(order).receivedQuantity()).isZero();
                db.sql("UPDATE product SET unit='packet' WHERE id=?").param(product).update();
                assertThatThrownBy(() -> receiving.receiveStock("too-many", receipt(product, supplier, order, "EXCESS", 60, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ORDER_QUANTITY_EXCEEDED"));
                assertThat(orders.get(order).receivedQuantity()).isZero();
                assertThat(db.sql("SELECT count(*) FROM receipt WHERE store_id=?").param(store).query(Long.class).single()).isZero();

                var firstRequest = receipt(product, supplier, order, "FIRST", 30, today);
                var first = receiving.receiveStock("delivery-1", firstRequest);
                assertThat(first.receiptResponse().purchaseOrderId()).isEqualTo(order.toString());
                assertThat(orders.get(order).status()).isEqualTo("PARTIALLY_RECEIVED");
                assertThat(orders.get(order).remainingQuantity()).isEqualTo(20);
                assertThatThrownBy(() -> receiving.receiveStock("excess-remaining", receipt(product, supplier, order, "SECOND", 21, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ORDER_QUANTITY_EXCEEDED"));
                // A later write failure must roll back the reserved order quantity too.
                assertThatThrownBy(() -> receiving.receiveStock("duplicate-batch", receipt(product, supplier, order, "FIRST", 20, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("DUPLICATE_BATCH"));
                assertThat(orders.get(order).receivedQuantity()).isEqualTo(30);
                receiving.receiveStock("delivery-2", receipt(product, supplier, order, "SECOND", 20, today));
                assertThat(orders.get(order).status()).isEqualTo("RECEIVED");
                assertThat(orders.get(order).remainingQuantity()).isZero();
                assertThat(receiving.receiveStock("delivery-1", firstRequest).replayed()).isTrue();
                assertThat(orders.get(order).receivedQuantity()).isEqualTo(50);
                var concurrentOrder = orders.create("concurrent-order", new CreatePurchaseOrderRequest("PO-RACE", product, supplier, 5L)).order();
                UUID secondActor = UUID.randomUUID();
                db.sql("INSERT INTO app_user(id,store_id,username,password_hash,role,active) VALUES(?,?,?,'!test-only!','MANAGER',true)")
                        .params(secondActor, store, "receiver-" + secondActor).update();
                var secondPrincipal = new AuthenticatedUser(secondActor, store, "receiver-" + secondActor, "!test-only!", "MANAGER", true);
                var start = new java.util.concurrent.CountDownLatch(1);
                try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
                    var firstDelivery = executor.submit(() -> concurrentDelivery(receiving, principal,
                            receipt(product, supplier, concurrentOrder.id(), "RACE-A", 4, today), start));
                    var secondDelivery = executor.submit(() -> concurrentDelivery(receiving, secondPrincipal,
                            receipt(product, supplier, concurrentOrder.id(), "RACE-B", 4, today), start));
                    start.countDown();
                    assertThat(java.util.List.of(firstDelivery.get(20, java.util.concurrent.TimeUnit.SECONDS),
                            secondDelivery.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                            .containsExactlyInAnyOrder("SAVED", "ORDER_QUANTITY_EXCEEDED");
                }
                assertThat(orders.get(concurrentOrder.id()).receivedQuantity()).isEqualTo(4);
                assertThat(db.sql("SELECT coalesce(sum(quantity),0) FROM receipt WHERE purchase_order_id=?")
                        .param(concurrentOrder.id()).query(Long.class).single()).isEqualTo(4);

                var foreignPrincipal = new AuthenticatedUser(UUID.randomUUID(), UUID.randomUUID(), "other-store", "!test-only!", "ADMIN", true);
                SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(foreignPrincipal, null, foreignPrincipal.getAuthorities()));
                assertThatThrownBy(() -> orders.get(order)).isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getCode()).isEqualTo("NOT_FOUND"));
                assertThat(orders.list(0, 20, false).totalElements()).isZero();
                SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
                assertThatThrownBy(() -> receiving.receiveStock("extra", receipt(product, supplier, order, "EXTRA", 1, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ORDER_QUANTITY_EXCEEDED"));
                assertThat(db.sql("SELECT coalesce(sum(quantity),0) FROM receipt WHERE purchase_order_id=?").param(order).query(Long.class).single()).isEqualTo(50);
                assertThat(db.sql("SELECT coalesce(sum(delta),0) FROM stock_movement WHERE store_id=?").param(store).query(Long.class).single()).isEqualTo(54);
                assertThat(orders.list(0, 20, true).totalElements()).isEqualTo(1);
                assertThat(orders.list(0, 20, false).totalElements()).isEqualTo(2);

                UUID otherProduct = UUID.randomUUID();
                db.sql("INSERT INTO product(id,store_id,sku,name,unit,selling_price) VALUES(?,?,'PO-OTHER','Water','bottle',20.00)").params(otherProduct, store).update();
                assertThatThrownBy(() -> receiving.receiveStock("wrong-product", receipt(otherProduct, supplier, order, "WRONG", 1, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("ORDER_DELIVERY_MISMATCH"));
                assertThatThrownBy(() -> receiving.receiveStock("foreign-order", receipt(product, supplier, UUID.randomUUID(), "FOREIGN", 1, today)))
                        .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("NOT_FOUND"));
                // Omitted optional order keeps both direct receiving and existing retry hashes compatible.
                var direct = new CreateReceiptRequest(product, supplier, "DIRECT", 2L, "22.00", today, today.plusDays(7));
                assertThat(app.getBean(ObjectMapper.class).writeValueAsString(direct)).doesNotContain("purchaseOrderId");
                receiving.receiveStock("direct", direct);
                assertThat(receiving.receiveStock("direct", direct).replayed()).isTrue();
                assertThat(orders.get(order).receivedQuantity()).isEqualTo(50);
            } finally { SecurityContextHolder.clearContext(); }

            // Exercise the real controllers, JSON binding, login session, CSRF and DB transaction together.
            db.sql("UPDATE app_user SET password_hash=? WHERE id=?")
                    .params(app.getBean(org.springframework.security.crypto.password.PasswordEncoder.class).encode("test-order-password"), actor).update();
            var http = org.springframework.test.web.servlet.setup.MockMvcBuilders
                    .webAppContextSetup((org.springframework.web.context.WebApplicationContext) app)
                    .addFilters(app.getBean("springSecurityFilterChain", jakarta.servlet.Filter.class)).build();
            var csrfResponse = http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/auth/csrf")).andReturn();
            var session = (org.springframework.mock.web.MockHttpSession) csrfResponse.getRequest().getSession();
            var mapper = app.getBean(ObjectMapper.class);
            String csrf = mapper.readTree(csrfResponse.getResponse().getContentAsString()).get("token").asText();
            http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/auth/login")
                    .session(session).header("X-CSRF-TOKEN", csrf).param("username", "buyer-" + actor).param("password", "test-order-password"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());
            var createdHttp = http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/purchase-orders")
                    .session(session).header("X-CSRF-TOKEN", csrf).header("Idempotency-Key", "http-order")
                    .contentType("application/json").content(mapper.writeValueAsString(new CreatePurchaseOrderRequest("HTTP-ORDER", product, supplier, 5L))))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated()).andReturn();
            UUID httpOrder = UUID.fromString(mapper.readTree(createdHttp.getResponse().getContentAsString()).get("data").get("id").asText());
            LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
            for (int delivery = 0; delivery < 2; delivery++) {
                var result = http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/receipts")
                        .session(session).header("X-CSRF-TOKEN", csrf).header("Idempotency-Key", UUID.randomUUID().toString())
                        .contentType("application/json").content(mapper.writeValueAsString(receipt(product, supplier, httpOrder, "HTTP-" + UUID.randomUUID(), 3, today))));
                if (delivery == 0) {
                    result.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
                            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.purchaseOrderId").value(httpOrder.toString()));
                } else {
                    result.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
                            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("ORDER_QUANTITY_EXCEEDED"));
                }
            }
            assertThat(db.sql("SELECT received_quantity FROM purchase_order WHERE id=?").param(httpOrder).query(Long.class).single()).isEqualTo(3);
            long cancellationVersion = db.sql("SELECT version FROM purchase_order WHERE id=?").param(httpOrder).query(Long.class).single();
            String cancellationBody = mapper.writeValueAsString(new com.freshloop.purchasing.request.CancelPurchaseOrderRequest("Supplier cannot supply the rest", cancellationVersion));
            for (boolean replay : new boolean[]{false, true}) {
                http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/purchase-orders/" + httpOrder + "/cancel")
                        .session(session).header("X-CSRF-TOKEN", csrf).header("Idempotency-Key", "http-cancel")
                        .contentType("application/json").content(cancellationBody))
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Idempotency-Replayed", Boolean.toString(replay)))
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.status").value("CANCELLED"))
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.cancelledQuantity").value(2))
                        .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.remainingQuantity").value(0));
            }
            http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/receipts")
                    .session(session).header("X-CSRF-TOKEN", csrf).header("Idempotency-Key", "http-after-cancel")
                    .contentType("application/json").content(mapper.writeValueAsString(receipt(product, supplier, httpOrder, "HTTP-LATE", 1, today))))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isConflict())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value("ORDER_CANCELLED"));
            assertThat(db.sql("SELECT received_quantity FROM purchase_order WHERE id=?").param(httpOrder).query(Long.class).single()).isEqualTo(3);
            assertThat(db.sql("SELECT count(*) FROM audit_event WHERE entity_id=? AND action='CANCEL_PURCHASE_ORDER'").param(httpOrder).query(Long.class).single()).isEqualTo(1);
            http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/purchase-orders/" + httpOrder + "/deliveries")
                    .session(session).param("page", "0").param("size", "1"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.order.receivedQuantity").value(3))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.order.cancelledQuantity").value(2))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.totalElements").value(1))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].quantity").value(3))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].unitCost").value("22.00"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].totalCost").value("66.00"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.items[0].batchId").isNotEmpty());
            http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/purchase-orders/" + httpOrder + "/deliveries")
                    .session(session).param("size", "0"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        }
    }

    private String concurrentDelivery(ReceivingService receiving, AuthenticatedUser principal,
            CreateReceiptRequest request, java.util.concurrent.CountDownLatch start) throws Exception {
        start.await();
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        try { receiving.receiveStock(UUID.randomUUID().toString(), request); return "SAVED"; }
        catch (ApiException e) { return e.getCode(); }
        finally { SecurityContextHolder.clearContext(); }
    }

    private CreateReceiptRequest receipt(UUID product, UUID supplier, UUID order, String batch, long quantity, LocalDate today) {
        return new CreateReceiptRequest(product, supplier, batch, quantity, "22.00", today, today.plusDays(7), order);
    }
}
