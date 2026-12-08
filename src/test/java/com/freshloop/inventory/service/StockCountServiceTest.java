package com.freshloop.inventory.service;

import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.*;
import com.freshloop.inventory.repository.*;
import com.freshloop.inventory.request.CreateStockCountRequest;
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

class StockCountServiceTest {
    final StoreService stores = mock(StoreService.class);
    final CurrentActorService actors = mock(CurrentActorService.class);
    final ProductRepository products = mock(ProductRepository.class);
    final InventoryBatchRepository batches = mock(InventoryBatchRepository.class);
    final StockCountRepository counts = mock(StockCountRepository.class);
    final StockMovementRepository movements = mock(StockMovementRepository.class);
    final AuditEventRepository audit = mock(AuditEventRepository.class);
    final IdempotencyRecordRepository retries = mock(IdempotencyRecordRepository.class);
    final Clock clock = Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);
    final StockCountService service = new StockCountService(stores, actors, products, batches, counts,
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
        batch.setReceivedQuantity(60); batch.setAvailableQuantity(60); batch.setVersion(7); batch.setStatus("BLOCKED");
        when(batches.findByStoreIdAndId(storeId, batchId)).thenReturn(Optional.of(batch));
        when(retries.findByStoreIdAndUserIdAndOperationAndRequestKey(eq(storeId), eq(actorId), eq("RECONCILE_STOCK"), anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(savedRetries.get(invocation.getArgument(3))));
        when(retries.saveAndFlush(any())).thenAnswer(invocation -> {
            IdempotencyRecord row = invocation.getArgument(0);
            savedRetries.put(row.getRequestKey(), row);
            return row;
        });
    }

    @Test void shortageRecordsSignedMovementAndPreservesReceiptAndStatus() {
        var result = service.reconcile(batchId, "count-1", new CreateStockCountRequest(50L, "  Shelf count  ", 7L));
        assertThat(result.count().previousQuantity()).isEqualTo(60);
        assertThat(result.count().countedQuantity()).isEqualTo(50);
        assertThat(result.count().delta()).isEqualTo(-10);
        assertThat(result.count().reason()).isEqualTo("Shelf count");
        assertThat(batch.getAvailableQuantity()).isEqualTo(50);
        assertThat(batch.getReceivedQuantity()).isEqualTo(60);
        assertThat(batch.getStatus()).isEqualTo("BLOCKED");
        var movement = org.mockito.ArgumentCaptor.forClass(StockMovement.class);
        verify(movements).save(movement.capture());
        assertThat(movement.getValue().getDelta()).isEqualTo(-10);
        assertThat(movement.getValue().getStockCountId()).isEqualTo(result.count().id());
        assertThat(movement.getValue().getType()).isEqualTo("ADJUSTMENT");
        verify(stores).increaseInventoryRevision(storeId);
    }

    @Test void extraStockCanExceedOriginalReceiptWithoutChangingIt() {
        var result = service.reconcile(batchId, "count-1", new CreateStockCountRequest(70L, "Extra stock found", 7L));
        assertThat(result.count().delta()).isEqualTo(10);
        assertThat(batch.getAvailableQuantity()).isEqualTo(70);
        assertThat(batch.getReceivedQuantity()).isEqualTo(60);
    }

    @Test void zeroCountEmptiesTheBatch() {
        var result = service.reconcile(batchId, "count-1", new CreateStockCountRequest(0L, "Shelf empty", 7L));
        assertThat(result.count().delta()).isEqualTo(-60);
        assertThat(batch.getAvailableQuantity()).isZero();
    }

    @Test void unchangedCountHasHistoryButDoesNotStaleTheForecast() {
        var result = service.reconcile(batchId, "count-1", new CreateStockCountRequest(60L, "Verified shelf count", 7L));
        assertThat(result.count().delta()).isZero();
        verify(counts).saveAndFlush(any());
        verify(movements).save(any());
        verify(stores, never()).increaseInventoryRevision(any());
    }

    @Test void staleCountCannotOverwriteANewerSaleBalance() {
        batch.setVersion(8); batch.setAvailableQuantity(55);
        assertThatThrownBy(() -> service.reconcile(batchId, "count-1", new CreateStockCountRequest(50L, "Shelf count", 7L)))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getCode()).isEqualTo("VERSION_CONFLICT"));
        assertThat(batch.getAvailableQuantity()).isEqualTo(55);
        verifyNoInteractions(counts, movements, audit);
    }

    @Test void identicalRetryReplaysEvenAfterStockChangesAgain() {
        var request = new CreateStockCountRequest(50L, "Shelf count", 7L);
        var first = service.reconcile(batchId, "count-1", request);
        batch.setAvailableQuantity(45); batch.setVersion(9);
        var replay = service.reconcile(batchId, "count-1", request);
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.count()).isEqualTo(first.count());
        assertThat(batch.getAvailableQuantity()).isEqualTo(45);
        verify(counts, times(1)).saveAndFlush(any());
        verify(movements, times(1)).save(any());
    }

    @Test void retryKeyCannotBeReusedWithDifferentCountOrBatch() {
        service.reconcile(batchId, "count-1", new CreateStockCountRequest(50L, "Shelf count", 7L));
        for (UUID id : new UUID[]{batchId, UUID.randomUUID()}) {
            long count = id.equals(batchId) ? 49L : 50L;
            assertThatThrownBy(() -> service.reconcile(id, "count-1", new CreateStockCountRequest(count, "Shelf count", 7L)))
                    .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getCode()).isEqualTo("IDEMPOTENCY_CONFLICT"));
        }
        verify(counts, times(1)).saveAndFlush(any());
    }

    @Test void otherStoreBatchIsNotFoundAndCannotBeChanged() {
        when(batches.findReferenceByStoreIdAndId(storeId, batchId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.reconcile(batchId, "count-1", new CreateStockCountRequest(50L, "Shelf count", 7L)))
                .isInstanceOfSatisfying(ApiException.class, error -> assertThat(error.getStatus().value()).isEqualTo(404));
        verifyNoInteractions(counts, movements, audit);
    }

    @Test void missingRetryKeyIsRejectedBeforeLockingOrWriting() {
        assertThatThrownBy(() -> service.reconcile(batchId, null, new CreateStockCountRequest(50L, "Shelf count", 7L)))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(actors, batches, counts, movements, audit);
    }
}
