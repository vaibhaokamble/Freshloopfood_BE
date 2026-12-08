package com.freshloop.inventory.service;

import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.*;
import com.freshloop.inventory.repository.*;
import com.freshloop.inventory.request.CreateSupplierReturnRequest;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.DevelopmentActor;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SupplierReturnServiceTest {
    final StoreService stores = mock(StoreService.class);
    final CurrentActorService actors = mock(CurrentActorService.class);
    final ProductRepository products = mock(ProductRepository.class);
    final InventoryBatchRepository batches = mock(InventoryBatchRepository.class);
    final SupplierReturnRepository returns = mock(SupplierReturnRepository.class);
    final StockMovementRepository movements = mock(StockMovementRepository.class);
    final AuditEventRepository audit = mock(AuditEventRepository.class);
    final IdempotencyRecordRepository retries = mock(IdempotencyRecordRepository.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
    final SupplierReturnService service = new SupplierReturnService(stores, actors, products, batches, returns,
            movements, audit, retries, clock, new tools.jackson.databind.json.JsonMapper());
    final UUID storeId = UUID.randomUUID(), batchId = UUID.randomUUID(), productId = UUID.randomUUID(), actorId = UUID.randomUUID();
    final InventoryBatch batch = new InventoryBatch();
    final Map<String, IdempotencyRecord> savedRetries = new HashMap<>();

    @BeforeEach void fixtures() {
        when(stores.getStoreId()).thenReturn(storeId);
        var actor = mock(DevelopmentActor.class);
        when(actor.getId()).thenReturn(actorId);
        when(actors.lockActor(storeId)).thenReturn(actor);
        when(actors.actorLabel(actorId)).thenReturn("manager");
        var reference = mock(InventoryBatchRepository.BatchReference.class);
        when(reference.getProductId()).thenReturn(productId);
        when(batches.findReferenceByStoreIdAndId(storeId, batchId)).thenReturn(Optional.of(reference));
        when(products.findByIdAndStoreId(productId, storeId)).thenReturn(Optional.of(new Product()));
        batch.setId(batchId); batch.setStoreId(storeId); batch.setProductId(productId);
        batch.setReceiptId(UUID.randomUUID()); batch.setReceivedQuantity(60); batch.setAvailableQuantity(60); batch.setVersion(7);
        batch.setUnitCost(new java.math.BigDecimal("22.10"));
        var receipt = new Receipt(); receipt.setSupplierId(UUID.randomUUID()); receipt.setPurchaseOrderId(UUID.randomUUID());
        batch.setReceipt(receipt);
        when(batches.findByStoreIdAndId(storeId, batchId)).thenReturn(Optional.of(batch));
        when(retries.findByStoreIdAndUserIdAndOperationAndRequestKey(eq(storeId), eq(actorId), eq("SUPPLIER_RETURN"), anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(savedRetries.get(invocation.getArgument(3))));
        when(retries.saveAndFlush(any())).thenAnswer(invocation -> {
            IdempotencyRecord row = invocation.getArgument(0);
            savedRetries.put(row.getRequestKey(), row);
            return row;
        });
    }

    @Test void partialReturnRecordsNegativeMovementAndReducesPhysicalStock() {
        var result = service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(20L, "  Damaged cartons  ", 7L));
        assertThat(result.returnRecord().quantity()).isEqualTo(20);
        assertThat(result.returnRecord().reason()).isEqualTo("Damaged cartons");
        assertThat(batch.getAvailableQuantity()).isEqualTo(40);
        var movement = org.mockito.ArgumentCaptor.forClass(StockMovement.class);
        verify(movements).save(movement.capture());
        assertThat(movement.getValue().getDelta()).isEqualTo(-20);
        assertThat(movement.getValue().getSupplierReturnId()).isEqualTo(result.returnRecord().id());
        assertThat(movement.getValue().getType()).isEqualTo("SUPPLIER_RETURN");
        verify(stores).increaseInventoryRevision(storeId);
    }

    @Test void returningAllAvailableStockLeavesZeroAndKeepsReceiptQuantity() {
        var result = service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(60L, "Supplier recall", 7L));
        assertThat(result.returnRecord().quantity()).isEqualTo(60);
        assertThat(batch.getAvailableQuantity()).isZero();
        assertThat(batch.getReceivedQuantity()).isEqualTo(60);
    }

    @Test void insufficientReturnDoesNotChangeStockOrWriteRecords() {
        assertThatThrownBy(() -> service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(61L, "Too many", 7L)))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getCode()).isEqualTo("INSUFFICIENT_STOCK"));
        assertThat(batch.getAvailableQuantity()).isEqualTo(60);
        verifyNoInteractions(returns, movements, audit);
    }

    @Test void staleReturnCannotOverwriteNewerBalance() {
        batch.setVersion(8); batch.setAvailableQuantity(55);
        assertThatThrownBy(() -> service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(10L, "Supplier issue", 7L)))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getCode()).isEqualTo("VERSION_CONFLICT"));
        assertThat(batch.getAvailableQuantity()).isEqualTo(55);
        verifyNoInteractions(returns, movements, audit);
    }

    @Test void identicalRetryReplaysWithoutDeductingAgain() {
        var request = new CreateSupplierReturnRequest(20L, "Damaged cartons", 7L);
        var first = service.returnStock(batchId, "return-1", request);
        batch.setAvailableQuantity(35); batch.setVersion(8);
        var replay = service.returnStock(batchId, "return-1", request);
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.returnRecord()).isEqualTo(first.returnRecord());
        assertThat(batch.getAvailableQuantity()).isEqualTo(35);
        verify(returns, times(1)).saveAndFlush(any());
        verify(movements, times(1)).save(any());
    }

    @Test void retryKeyCannotBeReusedWithDifferentPayload() {
        service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(20L, "Damaged cartons", 7L));
        assertThatThrownBy(() -> service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(19L, "Damaged cartons", 7L)))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getCode()).isEqualTo("IDEMPOTENCY_CONFLICT"));
        verify(returns, times(1)).saveAndFlush(any());
    }

    @Test void otherStoreBatchIsNotFoundAndCannotBeChanged() {
        when(batches.findReferenceByStoreIdAndId(storeId, batchId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.returnStock(batchId, "return-1", new CreateSupplierReturnRequest(10L, "Supplier issue", 7L)))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getStatus().value()).isEqualTo(404));
        verifyNoInteractions(returns, movements, audit);
    }

    @Test void missingRetryKeyIsRejectedBeforeLockingOrWriting() {
        assertThatThrownBy(() -> service.returnStock(batchId, null, new CreateSupplierReturnRequest(10L, "Supplier issue", 7L)))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(actors, batches, returns, movements, audit);
    }
}
