package com.freshloop.purchasing.service;

import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.purchasing.entity.PurchaseOrder;
import com.freshloop.purchasing.repository.PurchaseOrderRepository;
import com.freshloop.purchasing.request.CancelPurchaseOrderRequest;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.DevelopmentActor;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PurchaseOrderCancellationTest {
    final StoreService stores = mock(StoreService.class);
    final CurrentActorService actors = mock(CurrentActorService.class);
    final ProductRepository products = mock(ProductRepository.class);
    final PurchaseOrderRepository orders = mock(PurchaseOrderRepository.class);
    final IdempotencyRecordRepository retries = mock(IdempotencyRecordRepository.class);
    final AuditEventRepository audit = mock(AuditEventRepository.class);
    final UUID store = UUID.randomUUID(), actorId = UUID.randomUUID(), productId = UUID.randomUUID();
    final PurchaseOrder order = new PurchaseOrder();
    final Map<String, IdempotencyRecord> saved = new HashMap<>();
    final Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
    final PurchaseOrderService service = new PurchaseOrderService(stores, actors, products, mock(SupplierRepository.class),
            orders, retries, audit, clock, JsonMapper.builder().build());

    @BeforeEach void fixtures() {
        var actor = mock(DevelopmentActor.class);
        when(actor.getId()).thenReturn(actorId);
        when(stores.getStoreId()).thenReturn(store);
        when(actors.lockActor(store)).thenReturn(actor);
        when(actors.actorLabel(actorId)).thenReturn("manager");
        order.setStoreId(store); order.setProductId(productId); order.setReference("PO-50");
        order.setOrderedQuantity(50); order.setReceivedQuantity(30); order.setVersion(7);
        when(orders.findProductId(store, order.getId())).thenReturn(Optional.of(productId));
        when(products.findByIdAndStoreId(productId, store)).thenReturn(Optional.of(new Product()));
        when(orders.findLockedByStoreIdAndId(store, order.getId())).thenReturn(Optional.of(order));
        when(retries.findByStoreIdAndUserIdAndOperationAndRequestKey(eq(store), eq(actorId), eq("CANCEL_PURCHASE_ORDER"), anyString()))
                .thenAnswer(call -> Optional.ofNullable(saved.get(call.getArgument(3))));
        when(retries.saveAndFlush(any())).thenAnswer(call -> {
            IdempotencyRecord record = call.getArgument(0); saved.put(record.getRequestKey(), record); return record;
        });
    }

    @Test void cancelsOnlyUndeliveredQuantityAndRecordsWhoWhenAndWhy() {
        var result = service.cancel(order.getId(), "cancel-1", new CancelPurchaseOrderRequest("  Supplier out of stock  ", 7L));
        assertThat(result.order().status()).isEqualTo("CANCELLED");
        assertThat(result.order().orderedQuantity()).isEqualTo(50);
        assertThat(result.order().receivedQuantity()).isEqualTo(30);
        assertThat(result.order().cancelledQuantity()).isEqualTo(20);
        assertThat(result.order().remainingQuantity()).isZero();
        assertThat(result.order().cancellationReason()).isEqualTo("Supplier out of stock");
        assertThat(result.order().cancelledBy()).isEqualTo(actorId);
        assertThat(result.order().cancelledByLabel()).isEqualTo("manager");
        assertThat(result.order().cancelledAt()).isEqualTo(clock.instant());
        verify(audit).save(argThat(event -> event.getAction().equals("CANCEL_PURCHASE_ORDER") && event.getActorId().equals(actorId)));
        verify(stores, never()).increaseInventoryRevision(any());
    }

    @Test void unreceivedOrderCancelsItsWholeQuantity() {
        order.setReceivedQuantity(0);
        assertThat(service.cancel(order.getId(), "cancel-all", new CancelPurchaseOrderRequest("No longer needed", 7L))
                .order().cancelledQuantity()).isEqualTo(50);
    }

    @Test void completedOrderCannotBeCancelled() {
        order.setReceivedQuantity(50);
        assertCode("ORDER_FULLY_RECEIVED", () -> service.cancel(order.getId(), "complete", new CancelPurchaseOrderRequest("Stop", 7L)));
        verify(orders, never()).saveAndFlush(any()); verifyNoInteractions(audit);
    }

    @Test void staleVersionRequiresReviewingTheUpdatedBalance() {
        assertCode("VERSION_CONFLICT", () -> service.cancel(order.getId(), "stale", new CancelPurchaseOrderRequest("Stop", 6L)));
        assertThat(order.getCancelledAt()).isNull(); verifyNoInteractions(audit);
    }

    @Test void retryReplaysOriginalCancellationAndDoesNotWriteAgain() {
        var request = new CancelPurchaseOrderRequest("Supplier cancelled", 7L);
        var first = service.cancel(order.getId(), "same", request);
        order.setVersion(8);
        var replay = service.cancel(order.getId(), "same", request);
        assertThat(replay.replayed()).isTrue(); assertThat(replay.order()).isEqualTo(first.order());
        verify(orders, times(1)).saveAndFlush(any()); verify(audit, times(1)).save(any());
        assertCode("ORDER_CANCELLED", () -> service.cancel(order.getId(), "different-key", new CancelPurchaseOrderRequest("Another reason", 8L)));
    }

    @Test void retryKeyCannotChangeReasonVersionOrOrder() {
        service.cancel(order.getId(), "same", new CancelPurchaseOrderRequest("Stop", 7L));
        assertCode("IDEMPOTENCY_CONFLICT", () -> service.cancel(order.getId(), "same", new CancelPurchaseOrderRequest("Changed", 7L)));
        assertCode("IDEMPOTENCY_CONFLICT", () -> service.cancel(order.getId(), "same", new CancelPurchaseOrderRequest("Stop", 8L)));
        assertCode("IDEMPOTENCY_CONFLICT", () -> service.cancel(UUID.randomUUID(), "same", new CancelPurchaseOrderRequest("Stop", 7L)));
    }

    @Test void unknownOrForeignStoreOrderIsNotFoundBeforeProductLock() {
        assertCode("NOT_FOUND", () -> service.cancel(UUID.randomUUID(), "foreign", new CancelPurchaseOrderRequest("Stop", 7L)));
        verifyNoInteractions(products); verifyNoInteractions(audit);
    }

    @Test void missingIdempotencyKeyIsRejected() {
        assertCode("VALIDATION_ERROR", () -> service.cancel(order.getId(), null, new CancelPurchaseOrderRequest("Stop", 7L)));
        verifyNoInteractions(actors, orders, audit);
    }

    private void assertCode(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
