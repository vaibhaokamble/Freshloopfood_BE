package com.freshloop.purchasing.service;

import com.freshloop.inventory.repository.ReceiptRepository;
import com.freshloop.purchasing.entity.PurchaseOrder;
import com.freshloop.purchasing.response.PurchaseOrderResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class PurchaseOrderHistoryServiceTest {
    final PurchaseOrderService orders = mock(PurchaseOrderService.class);
    final ReceiptRepository receipts = mock(ReceiptRepository.class);
    final StoreService stores = mock(StoreService.class);
    final PurchaseOrderHistoryService service = new PurchaseOrderHistoryService(orders, receipts, stores);
    final UUID store = UUID.randomUUID(), id = UUID.randomUUID();

    @Test void includesOriginalDeliveryFactsAndExactCostsWithOrderTotals() {
        var order = new PurchaseOrder(); order.setId(id); order.setOrderedQuantity(50); order.setReceivedQuantity(30);
        when(orders.get(id)).thenReturn(PurchaseOrderResponse.from(order)); when(stores.getStoreId()).thenReturn(store);
        var delivery = mock(ReceiptRepository.OrderDelivery.class);
        UUID receipt = UUID.randomUUID(), batch = UUID.randomUUID();
        when(delivery.getReceiptId()).thenReturn(receipt); when(delivery.getBatchId()).thenReturn(batch);
        when(delivery.getBatchCode()).thenReturn("MILK-A"); when(delivery.getQuantity()).thenReturn(30L);
        when(delivery.getUnitCost()).thenReturn(new BigDecimal("22.10"));
        when(delivery.getReceivedOn()).thenReturn(LocalDate.of(2026, 12, 7)); when(delivery.getActorUsername()).thenReturn("manager");
        when(receipts.findOrderDeliveries(store, id, PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(delivery), PageRequest.of(0, 10), 1));
        var result = service.get(id, 0, 10);
        assertThat(result.order().receivedQuantity()).isEqualTo(30); assertThat(result.order().remainingQuantity()).isEqualTo(20);
        var item = result.items().getFirst();
        assertThat(item.receiptId()).isEqualTo(receipt); assertThat(item.batchId()).isEqualTo(batch);
        assertThat(item.quantity()).isEqualTo(30); assertThat(item.unitCost()).isEqualTo("22.10");
        assertThat(item.totalCost()).isEqualTo("663.00"); assertThat(item.actorLabel()).isEqualTo("manager");
    }

    @Test void invalidPaginationIsRejectedBeforeAnyDatabaseRead() {
        for (int[] pagination : new int[][]{{-1, 10}, {0, 0}, {0, 101}, {Integer.MAX_VALUE, 100}})
            assertThatThrownBy(() -> service.get(id, pagination[0], pagination[1]))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getCode()).isEqualTo("VALIDATION_ERROR"));
        verifyNoInteractions(orders, stores, receipts);
    }

    @Test void foreignOrUnknownOrderIsRejectedBeforeReadingItsDeliveries() {
        when(orders.get(id)).thenThrow(new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Purchase order not found."));
        assertThatThrownBy(() -> service.get(id, 0, 10)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        verifyNoInteractions(receipts);
    }

    @Test void emptyDeliveryHistoryStillReturnsTheOrder() {
        var order = new PurchaseOrder(); order.setId(id); order.setOrderedQuantity(50);
        when(orders.get(id)).thenReturn(PurchaseOrderResponse.from(order)); when(stores.getStoreId()).thenReturn(store);
        when(receipts.findOrderDeliveries(store, id, PageRequest.of(0, 10))).thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 10), 0));
        var result = service.get(id, 0, 10);
        assertThat(result.items()).isEmpty(); assertThat(result.totalElements()).isZero();
        assertThat(result.order().remainingQuantity()).isEqualTo(50);
    }
}
