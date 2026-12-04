package com.freshloop.inventory.service;

import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.inventory.request.UpdateBatchStatusRequest;
import com.freshloop.inventory.response.BatchResponse;
import com.freshloop.inventory.response.BatchStatusChangeDetails;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class BatchStatusService {
    private final StoreService storeService;
    private final DevelopmentActorRepository developmentActorRepository;
    private final ProductRepository productRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final AuditEventRepository auditEventRepository;
    private final ObjectMapper objectMapper;
    private final Clock applicationClock;

    @Transactional(timeout = 10)
    public BatchResponse updateBatchStatus(UUID batchId, UpdateBatchStatusRequest updateBatchStatusRequest) {
        UUID storeId = storeService.getStoreId();
        var actor = developmentActorRepository.findByStoreIdAndUsername(storeId, "local-development-"+storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACTOR_UNAVAILABLE", "Initialize the development actor first."));
        // A projection avoids caching batch state before waiting for the inventory product lock.
        var batchReference = inventoryBatchRepository.findReferenceByStoreIdAndId(storeId, batchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Batch not found."));
        productRepository.findByIdAndStoreId(batchReference.getProductId(), storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        var batch = inventoryBatchRepository.findByStoreIdAndId(storeId, batchId).orElseThrow();
        if (batch.getVersion() != updateBatchStatusRequest.version()) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Batch changed. Reload and review its current status before making changes.");
        }
        if (!batch.getStatus().equals(updateBatchStatusRequest.status())) {
            String previousStatus = batch.getStatus();
            batch.setStatus(updateBatchStatusRequest.status());
            inventoryBatchRepository.saveAndFlush(batch);
            storeService.increaseInventoryRevision(storeId);
            var details = new BatchStatusChangeDetails(previousStatus, batch.getStatus(),
                    updateBatchStatusRequest.reason().strip(), batch.getVersion(), batch.getAvailableQuantity());
            var auditEvent = new AuditEvent();
            auditEvent.setStoreId(storeId);
            auditEvent.setActorId(actor.getId());
            auditEvent.setAction("BLOCKED".equals(batch.getStatus()) ? "BLOCK_BATCH" : "UNBLOCK_BATCH");
            auditEvent.setEntityType("INVENTORY_BATCH");
            auditEvent.setEntityId(batch.getId());
            auditEvent.setAfterJson(objectMapper.writeValueAsString(details));
            auditEventRepository.save(auditEvent);
        }
        LocalDate businessDate = LocalDate.now(applicationClock.withZone(storeService.getStoreZoneId()));
        return BatchResponse.from(batch, businessDate);
    }
}
