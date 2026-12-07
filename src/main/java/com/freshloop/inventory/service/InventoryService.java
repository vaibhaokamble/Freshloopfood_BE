package com.freshloop.inventory.service;

import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.inventory.repository.StockMovementRepository;
import com.freshloop.inventory.response.BatchPageResponse;
import com.freshloop.inventory.response.BatchResponse;
import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.inventory.response.MovementPageResponse;
import com.freshloop.inventory.response.BatchStatusChangePageResponse;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import tools.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.data.domain.Page;
import com.freshloop.inventory.entity.InventoryBatch;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class InventoryService {
    private final InventoryBatchRepository inventoryBatchRepository;
    private final StockMovementRepository stockMovementRepository;
    private final StoreService storeService;
    private final CurrentActorService currentActorService;
    private final Clock applicationClock;
    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;

    private LocalDate today() {
        return LocalDate.now(applicationClock.withZone(storeService.getStoreZoneId()));
    }

    private PageRequest pageRequest(int page, int size, Sort sort) {
        int pageSize = Math.min(size, 100);
        if (page < 0 || size < 1 || (long) page * pageSize > Integer.MAX_VALUE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose a valid page and positive page size.");
        }
        return PageRequest.of(page, pageSize, sort);
    }

    public BatchPageResponse listBatches(UUID productId, String status, boolean includeEmpty, int page, int size) {
        var pageable = pageRequest(page, size, Sort.by("expiresOn", "receivedOn", "id"));
        UUID storeId = storeService.getStoreId();
        long minimumQuantity = includeEmpty ? -1 : 0;
        if (status != null && !List.of("ACTIVE", "BLOCKED").contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Status must be ACTIVE or BLOCKED.");
        }
        Page<InventoryBatch> batches;
        if (status == null) {
            batches = productId == null
                    ? inventoryBatchRepository.findByStoreIdAndAvailableQuantityGreaterThan(storeId, minimumQuantity, pageable)
                    : inventoryBatchRepository.findByStoreIdAndProductIdAndAvailableQuantityGreaterThan(storeId, productId, minimumQuantity, pageable);
        } else {
            batches = productId == null
                    ? inventoryBatchRepository.findByStoreIdAndStatusAndAvailableQuantityGreaterThan(storeId, status, minimumQuantity, pageable)
                    : inventoryBatchRepository.findByStoreIdAndProductIdAndStatusAndAvailableQuantityGreaterThan(storeId, productId, status, minimumQuantity, pageable);
        }
        return BatchPageResponse.from(batches, today());
    }

    public BatchResponse getBatch(UUID batchId) {
        return inventoryBatchRepository.findByStoreIdAndId(storeService.getStoreId(), batchId)
                .map(batch -> BatchResponse.from(batch, today()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Batch not found."));
    }

    public MovementPageResponse getMovements(UUID batchId, int page, int size) {
        getBatch(batchId);
        return MovementPageResponse.from(stockMovementRepository.findByStoreIdAndBatchId(
                storeService.getStoreId(), batchId,
                pageRequest(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"))), currentActorService::actorLabel);
    }

    public BatchStatusChangePageResponse getStatusChanges(UUID batchId, int page, int size) {
        getBatch(batchId);
        return BatchStatusChangePageResponse.from(auditEventRepository.findByStoreIdAndEntityTypeAndEntityIdAndActionIn(
                storeService.getStoreId(), "INVENTORY_BATCH", batchId, List.of("BLOCK_BATCH", "UNBLOCK_BATCH"),
                pageRequest(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"))), objectMapper,
                currentActorService::actorLabel);
    }
}
