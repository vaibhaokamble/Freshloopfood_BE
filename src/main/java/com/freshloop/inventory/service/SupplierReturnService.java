package com.freshloop.inventory.service;

import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.StockMovement;
import com.freshloop.inventory.entity.SupplierReturn;
import com.freshloop.inventory.repository.*;
import com.freshloop.inventory.request.CreateSupplierReturnRequest;
import com.freshloop.inventory.response.SupplierReturnResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class SupplierReturnService {
    private static final String OPERATION = "SUPPLIER_RETURN";
    private final StoreService storeService;
    private final CurrentActorService actors;
    private final ProductRepository products;
    private final InventoryBatchRepository batches;
    private final SupplierReturnRepository returns;
    private final StockMovementRepository movements;
    private final AuditEventRepository audit;
    private final IdempotencyRecordRepository retries;
    private final java.time.Clock clock;
    private final ObjectMapper mapper;

    public record Result(SupplierReturnResponse returnRecord, boolean replayed) {}
    public record ReturnPage(List<SupplierReturnResponse> items, int page, int size, long totalElements, int totalPages) {}
    public record Payload(UUID batchId, CreateSupplierReturnRequest request) {}

    @Transactional(timeout = 10)
    public Result returnStock(UUID batchId, String key, CreateSupplierReturnRequest request) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,128}"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Send a valid Idempotency-Key header.");
        UUID storeId = storeService.getStoreId();
        var actor = actors.lockActor(storeId);
        var normalized = new CreateSupplierReturnRequest(request.quantity(), request.reason().strip(), request.version());
        String payloadHash = hash(new Payload(batchId, normalized));
        var previous = retries.findByStoreIdAndUserIdAndOperationAndRequestKey(storeId, actor.getId(), OPERATION, key);
        if (previous.isPresent()) {
            if (!previous.get().getPayloadHash().equals(payloadHash))
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "Retry the original return or start a new supplier return.");
            return new Result(mapper.readValue(previous.get().getResponseJson(), SupplierReturnResponse.class), true);
        }
        var reference = batches.findReferenceByStoreIdAndId(storeId, batchId).orElseThrow(this::notFound);
        products.findByIdAndStoreId(reference.getProductId(), storeId).orElseThrow(this::notFound);
        var batch = batches.findByStoreIdAndId(storeId, batchId).orElseThrow(this::notFound);
        if (batch.getVersion() != normalized.version())
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Stock changed since you opened this batch. Reload and try again.");
        if (normalized.quantity() > batch.getAvailableQuantity())
            throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", "Return quantity exceeds the current physical stock.");

        batch.setAvailableQuantity(batch.getAvailableQuantity() - normalized.quantity());
        batches.saveAndFlush(batch);
        var receipt = batch.getReceipt();
        var value = new SupplierReturn();
        value.setStoreId(storeId);
        value.setBatchId(batchId);
        value.setReceiptId(batch.getReceiptId());
        value.setSupplierId(receipt.getSupplierId());
        value.setPurchaseOrderId(receipt.getPurchaseOrderId());
        value.setQuantity(normalized.quantity());
        value.setUnitCost(batch.getUnitCost());
        value.setReason(normalized.reason());
        value.setCreatedBy(actor.getId());
        value.setBatchVersion(batch.getVersion());
        returns.saveAndFlush(value);

        var movement = new StockMovement();
        movement.setStoreId(storeId);
        movement.setBatchId(batchId);
        movement.setSupplierReturnId(value.getId());
        movement.setActorId(actor.getId());
        movement.setDelta(-normalized.quantity());
        movement.setType("SUPPLIER_RETURN");
        movements.save(movement);
        storeService.increaseInventoryRevision(storeId);

        var response = SupplierReturnResponse.from(value, actors.actorLabel(actor.getId()));
        String responseJson = mapper.writeValueAsString(response);
        var auditEvent = new AuditEvent();
        auditEvent.setStoreId(storeId);
        auditEvent.setActorId(actor.getId());
        auditEvent.setAction("RETURN_STOCK_TO_SUPPLIER");
        auditEvent.setEntityType("SUPPLIER_RETURN");
        auditEvent.setEntityId(value.getId());
        auditEvent.setAfterJson(responseJson);
        audit.save(auditEvent);

        var retryRecord = new IdempotencyRecord();
        retryRecord.setStoreId(storeId);
        retryRecord.setUserId(actor.getId());
        retryRecord.setOperation(OPERATION);
        retryRecord.setRequestKey(key);
        retryRecord.setPayloadHash(payloadHash);
        retryRecord.setResourceId(value.getId());
        retryRecord.setResponseStatus(201);
        retryRecord.setResponseJson(responseJson);
        retries.saveAndFlush(retryRecord);
        return new Result(response, false);
    }

    @Transactional(readOnly = true)
    public ReturnPage history(UUID batchId, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose a valid page and positive page size.");
        UUID storeId = storeService.getStoreId();
        if (batches.findReferenceByStoreIdAndId(storeId, batchId).isEmpty()) throw notFound();
        var result = returns.findByStoreIdAndBatchId(storeId, batchId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new ReturnPage(result.getContent().stream().map(value ->
                SupplierReturnResponse.from(value, actors.actorLabel(value.getCreatedBy()))).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Batch not found.");
    }

    private String hash(Payload payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
