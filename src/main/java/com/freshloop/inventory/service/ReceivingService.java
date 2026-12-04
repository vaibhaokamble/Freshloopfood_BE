package com.freshloop.inventory.service;

import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.InventoryBatch;
import com.freshloop.inventory.entity.Receipt;
import com.freshloop.inventory.entity.StockMovement;
import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.inventory.repository.ReceiptRepository;
import com.freshloop.inventory.repository.StockMovementRepository;
import com.freshloop.inventory.request.CreateReceiptRequest;
import com.freshloop.inventory.response.ReceiptResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class ReceivingService {
    private final StoreService storeService;
    private final DevelopmentActorRepository developmentActorRepository;
    private final ProductRepository productRepository;
    private final SupplierRepository supplierRepository;
    private final ReceiptRepository receiptRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final StockMovementRepository stockMovementRepository;
    private final AuditEventRepository auditEventRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final Clock applicationClock;
    private final ObjectMapper objectMapper;

    public record ReceiptResult(ReceiptResponse receiptResponse, boolean replayed) {}
    public record ReceivingContext(String timezone, LocalDate businessDate, String actorLabel) {}

    public ReceivingContext getReceivingContext() {
        var zoneId = storeService.getStoreZoneId();
        return new ReceivingContext(zoneId.getId(), LocalDate.now(applicationClock.withZone(zoneId)), "Local development");
    }

    private String hashPayload(CreateReceiptRequest createReceiptRequest) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsString(createReceiptRequest).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required.", exception);
        }
    }

    @Transactional(timeout = 10)
    public ReceiptResult receiveStock(String idempotencyKey, CreateReceiptRequest createReceiptRequest) {
        if (idempotencyKey == null || !idempotencyKey.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Send an Idempotency-Key header with 1 to 128 letters, digits, dots, underscores, colons or hyphens.");
        }
        UUID storeId = storeService.getStoreId();
        var unitCost = new BigDecimal(createReceiptRequest.unitCost()).setScale(2, RoundingMode.UNNECESSARY);
        var normalizedRequest = new CreateReceiptRequest(createReceiptRequest.productId(),
                createReceiptRequest.supplierId(), createReceiptRequest.batchCode().strip(),
                createReceiptRequest.quantity(), unitCost.toPlainString(),
                createReceiptRequest.receivedOn(), createReceiptRequest.expiresOn());
        String payloadHash = hashPayload(normalizedRequest);

        // Locking the actor serializes this actor's retry checks before any product lock is acquired.
        var actor = developmentActorRepository.findByStoreIdAndUsername(
                storeId, "local-development-" + storeId).orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACTOR_UNAVAILABLE", "Initialize the development actor first."));
        var previous = idempotencyRecordRepository.findByStoreIdAndUserIdAndOperationAndRequestKey(
                storeId, actor.getId(), "RECEIVE_STOCK", idempotencyKey);
        if (previous.isPresent()) {
            if (!previous.get().getPayloadHash().equals(payloadHash)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "This request key was used with different receipt details. Use the original details or start a new receipt.");
            }
            return new ReceiptResult(objectMapper.readValue(previous.get().getResponseJson(), ReceiptResponse.class), true);
        }

        var product = productRepository.findByIdAndStoreId(normalizedRequest.productId(), storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        var supplier = supplierRepository.findByIdAndStoreId(normalizedRequest.supplierId(), storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Supplier not found."));
        if (!product.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "PRODUCT_INACTIVE", "Activate the product before receiving stock.");
        }
        if (!supplier.isActive()) {
            throw new ApiException(HttpStatus.CONFLICT, "SUPPLIER_INACTIVE", "Activate the supplier before receiving stock.");
        }
        LocalDate today = getReceivingContext().businessDate();
        if (normalizedRequest.receivedOn().isAfter(today)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Received date cannot be in the future.");
        }
        if (!normalizedRequest.expiresOn().isAfter(today)
                || !normalizedRequest.expiresOn().isAfter(normalizedRequest.receivedOn())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Expiry must be after the received date and the store's current date.");
        }
        if (inventoryBatchRepository.existsByStoreIdAndProductIdAndBatchCode(
                storeId, product.getId(), normalizedRequest.batchCode())) {
            throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_BATCH", "This product already has a batch with that code.");
        }

        var receipt = new Receipt();
        receipt.setStoreId(storeId);
        receipt.setProductId(product.getId());
        receipt.setSupplierId(supplier.getId());
        receipt.setBatchCode(normalizedRequest.batchCode());
        receipt.setQuantity(normalizedRequest.quantity());
        receipt.setUnitCost(unitCost);
        receipt.setReceivedOn(normalizedRequest.receivedOn());
        receipt.setExpiresOn(normalizedRequest.expiresOn());
        receipt.setCreatedBy(actor.getId());
        receiptRepository.saveAndFlush(receipt);

        var batch = new InventoryBatch();
        batch.setStoreId(storeId);
        batch.setProductId(product.getId());
        batch.setReceiptId(receipt.getId());
        batch.setBatchCode(receipt.getBatchCode());
        batch.setReceivedOn(receipt.getReceivedOn());
        batch.setExpiresOn(receipt.getExpiresOn());
        batch.setReceivedQuantity(receipt.getQuantity());
        batch.setAvailableQuantity(receipt.getQuantity());
        batch.setUnitCost(unitCost);
        batch.setStatus("ACTIVE");
        inventoryBatchRepository.saveAndFlush(batch);

        var movement = new StockMovement();
        movement.setStoreId(storeId);
        movement.setBatchId(batch.getId());
        movement.setReceiptId(receipt.getId());
        movement.setActorId(actor.getId());
        movement.setDelta(receipt.getQuantity());
        movement.setType("RECEIPT");
        stockMovementRepository.save(movement);

        if (product.getObservationStartDate() == null) {
            product.setObservationStartDate(receipt.getReceivedOn());
        }
        storeService.increaseInventoryRevision(storeId);

        var receiptResponse = ReceiptResponse.from(receipt, batch);
        String responseJson = objectMapper.writeValueAsString(receiptResponse);
        var auditEvent = new AuditEvent();
        auditEvent.setStoreId(storeId);
        auditEvent.setActorId(actor.getId());
        auditEvent.setAction("RECEIVE_STOCK");
        auditEvent.setEntityType("RECEIPT");
        auditEvent.setEntityId(receipt.getId());
        auditEvent.setAfterJson(responseJson);
        auditEventRepository.save(auditEvent);

        var retryRecord = new IdempotencyRecord();
        retryRecord.setStoreId(storeId);
        retryRecord.setUserId(actor.getId());
        retryRecord.setOperation("RECEIVE_STOCK");
        retryRecord.setRequestKey(idempotencyKey);
        retryRecord.setPayloadHash(payloadHash);
        retryRecord.setResourceId(receipt.getId());
        retryRecord.setResponseStatus(201);
        retryRecord.setResponseJson(responseJson);
        idempotencyRecordRepository.saveAndFlush(retryRecord);
        return new ReceiptResult(receiptResponse, false);
    }

    @Transactional(readOnly = true)
    public ReceiptResponse getReceipt(UUID receiptId) {
        UUID storeId = storeService.getStoreId();
        var receipt = receiptRepository.findByStoreIdAndId(storeId, receiptId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Receipt not found."));
        var batch = inventoryBatchRepository.findByStoreIdAndReceiptId(storeId, receiptId).orElseThrow();
        return ReceiptResponse.from(receipt, batch);
    }
}
