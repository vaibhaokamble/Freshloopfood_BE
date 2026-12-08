package com.freshloop.purchasing.service;

import com.freshloop.shared.audit.entity.DevelopmentActor;
import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.purchasing.repository.PurchaseOrderRepository;
import com.freshloop.purchasing.request.CreatePurchaseOrderRequest;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import com.freshloop.supplier.entity.Supplier;
import com.freshloop.supplier.repository.SupplierRepository;
import java.time.Clock;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PurchaseOrderServiceTest {
    @Test void storedCreationResponsesFromV015RemainReadable() {
        String oldResponse = """
                {"id":"00000000-0000-0000-0000-000000000001","reference":"PO-50",
                 "productId":"00000000-0000-0000-0000-000000000002","supplierId":"00000000-0000-0000-0000-000000000003",
                 "productName":"Milk","sku":"MILK","unit":"packet","supplierName":"Supplier",
                 "orderedQuantity":50,"receivedQuantity":0,"remainingQuantity":50,"status":"OPEN","createdAt":"2026-12-07T10:00:00Z"}
                """;
        var response = JsonMapper.builder().build().readValue(oldResponse, com.freshloop.purchasing.response.PurchaseOrderResponse.class);
        assertThat(response.version()).isZero(); assertThat(response.cancelledQuantity()).isZero();
        assertThat(response.cancelledAt()).isNull(); assertThat(response.remainingQuantity()).isEqualTo(50);
    }

    @Test void concurrentDuplicateReferenceReturnsAConflictAndWritesNoAuditOrRetry() {
        UUID store = UUID.randomUUID(), productId = UUID.randomUUID(), supplierId = UUID.randomUUID();
        var stores = mock(StoreService.class);
        var actors = mock(CurrentActorService.class);
        var products = mock(ProductRepository.class);
        var suppliers = mock(SupplierRepository.class);
        var orders = mock(PurchaseOrderRepository.class);
        var retries = mock(IdempotencyRecordRepository.class);
        var audit = mock(AuditEventRepository.class);
        var actor = mock(DevelopmentActor.class);
        when(actor.getId()).thenReturn(UUID.randomUUID());
        var product = new Product(); product.setId(productId);
        var supplier = new Supplier(); supplier.setId(supplierId);
        when(stores.getStoreId()).thenReturn(store);
        when(actors.lockActor(store)).thenReturn(actor);
        when(products.findByIdAndStoreId(productId, store)).thenReturn(Optional.of(product));
        when(suppliers.findByIdAndStoreId(supplierId, store)).thenReturn(Optional.of(supplier));
        when(orders.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("Duplicate reference",
                new org.hibernate.exception.ConstraintViolationException("Duplicate reference", new java.sql.SQLException("duplicate", "23505"), "purchase_order_reference_unique")));
        var service = new PurchaseOrderService(stores, actors, products, suppliers, orders, retries, audit, Clock.systemUTC(), JsonMapper.builder().build());
        assertThatThrownBy(() -> service.create("new-order", new CreatePurchaseOrderRequest("PO-50", productId, supplierId, 50L)))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("DUPLICATE_ORDER_REFERENCE"); assertThat(e.getStatus().value()).isEqualTo(409);
                });
        verify(retries, never()).saveAndFlush(any());
        verifyNoInteractions(audit);
    }
}
