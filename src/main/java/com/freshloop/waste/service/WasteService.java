package com.freshloop.waste.service;

import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.StockMovement;
import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.inventory.repository.StockMovementRepository;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import com.freshloop.waste.entity.WasteEvent;
import com.freshloop.waste.repository.WasteEventRepository;
import com.freshloop.waste.request.CreateWasteRequest;
import com.freshloop.waste.response.WastePageResponse;
import com.freshloop.waste.response.WasteResponse;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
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
public class WasteService {
    private static final String RECORD_WASTE = "RECORD_WASTE";
    private static final BigDecimal MAX_TOTAL_COST = new BigDecimal("999999999999.99");

    private final StoreService storeService;
    private final DevelopmentActorRepository developmentActorRepository;
    private final ProductRepository productRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final WasteEventRepository wasteEventRepository;
    private final StockMovementRepository stockMovementRepository;
    private final AuditEventRepository auditEventRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final Clock applicationClock;
    private final ObjectMapper objectMapper;

    public record WasteResult(WasteResponse wasteResponse, boolean replayed) {}

    @Transactional(timeout = 10)
    public WasteResult recordWaste(String idempotencyKey, CreateWasteRequest createWasteRequest) {
        if (idempotencyKey == null || !idempotencyKey.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Send an Idempotency-Key header with 1 to 128 letters, digits, dots, underscores, colons or hyphens.");
        }
        String note = createWasteRequest.note() == null ? "" : createWasteRequest.note().strip();
        if ("OTHER".equals(createWasteRequest.reason()) && note.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Enter a note for the Other reason.");
        }
        var normalizedRequest = new CreateWasteRequest(createWasteRequest.batchId(), createWasteRequest.quantity(),
                createWasteRequest.reason(), note.isEmpty() ? null : note);
        String payloadHash = hashPayload(normalizedRequest);
        UUID storeId = storeService.getStoreId();
        UUID actorId = developmentActorRepository.findByStoreIdAndUsername(storeId, "local-development-" + storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACTOR_UNAVAILABLE",
                        "Initialize the development actor first.")).getId();
        var previous = idempotencyRecordRepository.findByStoreIdAndUserIdAndOperationAndRequestKey(
                storeId, actorId, RECORD_WASTE, idempotencyKey);
        if (previous.isPresent()) {
            var retryRecord = previous.get();
            if (!retryRecord.getPayloadHash().equals(payloadHash)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "This request key was used with different waste details. Use the original details or start a new waste entry.");
            }
            return new WasteResult(objectMapper.readValue(retryRecord.getResponseJson(), WasteResponse.class), true);
        }

        // Resolve the product without loading stale batch state into the persistence context.
        UUID batchId = normalizedRequest.batchId();
        var batchReference = inventoryBatchRepository.findReferenceByStoreIdAndId(storeId, batchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Batch not found."));
        var product = productRepository.findByIdAndStoreId(batchReference.getProductId(), storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        var batch = inventoryBatchRepository.findByStoreIdAndId(storeId, batchId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Batch not found."));
        long quantity = normalizedRequest.quantity();
        if (quantity > batch.getAvailableQuantity()) {
            throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK",
                    "Only " + batch.getAvailableQuantity() + " " + product.getUnit() + " remain in this batch.");
        }
        var recordedAt = applicationClock.instant().truncatedTo(ChronoUnit.MICROS);
        LocalDate businessDate = recordedAt.atZone(storeService.getStoreZoneId()).toLocalDate();
        if ("EXPIRED".equals(normalizedRequest.reason()) && batch.getExpiresOn().isAfter(businessDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "This batch has not reached its expiry date.");
        }
        BigDecimal totalCost = batch.getUnitCost().multiply(BigDecimal.valueOf(quantity));
        if (totalCost.compareTo(MAX_TOTAL_COST) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Waste total cost must be at most 999999999999.99.");
        }

        var wasteEvent = new WasteEvent();
        wasteEvent.setStoreId(storeId);
        wasteEvent.setBatchId(batchId);
        wasteEvent.setProductId(product.getId());
        wasteEvent.setProductName(product.getName());
        wasteEvent.setStockKeepingUnit(product.getStockKeepingUnit());
        wasteEvent.setUnit(product.getUnit());
        wasteEvent.setBatchCode(batch.getBatchCode());
        wasteEvent.setQuantity(quantity);
        wasteEvent.setReason(normalizedRequest.reason());
        wasteEvent.setNote(normalizedRequest.note());
        wasteEvent.setUnitCost(batch.getUnitCost());
        wasteEvent.setTotalCost(totalCost);
        wasteEvent.setCreatedBy(actorId);
        wasteEvent.setCreatedAt(recordedAt);
        wasteEventRepository.saveAndFlush(wasteEvent);

        batch.setAvailableQuantity(batch.getAvailableQuantity() - quantity);
        inventoryBatchRepository.saveAndFlush(batch);
        var movement = new StockMovement();
        movement.setStoreId(storeId);
        movement.setBatchId(batchId);
        movement.setWasteEventId(wasteEvent.getId());
        movement.setActorId(actorId);
        movement.setType("WASTE");
        movement.setDelta(-quantity);
        stockMovementRepository.save(movement);
        storeService.increaseInventoryRevision(storeId);

        var wasteResponse = WasteResponse.from(wasteEvent);
        String responseJson = objectMapper.writeValueAsString(wasteResponse);
        var auditEvent = new AuditEvent();
        auditEvent.setStoreId(storeId);
        auditEvent.setActorId(actorId);
        auditEvent.setAction(RECORD_WASTE);
        auditEvent.setEntityType("WASTE_EVENT");
        auditEvent.setEntityId(wasteEvent.getId());
        auditEvent.setAfterJson(responseJson);
        auditEventRepository.save(auditEvent);

        var retryRecord = new IdempotencyRecord();
        retryRecord.setStoreId(storeId);
        retryRecord.setUserId(actorId);
        retryRecord.setOperation(RECORD_WASTE);
        retryRecord.setRequestKey(idempotencyKey);
        retryRecord.setPayloadHash(payloadHash);
        retryRecord.setResourceId(wasteEvent.getId());
        retryRecord.setResponseStatus(201);
        retryRecord.setResponseJson(responseJson);
        idempotencyRecordRepository.saveAndFlush(retryRecord);
        return new WasteResult(wasteResponse, false);
    }

    @Transactional(readOnly = true)
    public WasteResponse getWaste(UUID wasteEventId) {
        return wasteEventRepository.findByStoreIdAndId(storeService.getStoreId(), wasteEventId)
                .map(WasteResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Waste event not found."));
    }

    @Transactional(readOnly = true)
    public WastePageResponse listWaste(UUID productId, LocalDate from, LocalDate to, int page, int size) {
        if ((from != null && (from.getYear() < 1 || from.getYear() > 9999))
                || (to != null && (to.getYear() < 1 || to.getYear() > 9999))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose calendar years from 1 to 9999.");
        }
        var zoneId = storeService.getStoreZoneId();
        LocalDate endDate = to == null ? LocalDate.now(applicationClock.withZone(zoneId)) : to;
        LocalDate startDate = from == null ? endDate.minusDays(30) : from;
        int pageSize = Math.min(size, 100);
        if (startDate.getYear() < 1 || endDate.getYear() > 9999 || startDate.isAfter(endDate)
                || ChronoUnit.DAYS.between(startDate, endDate) > 365 || page < 0 || size < 1
                || (long) page * pageSize > Integer.MAX_VALUE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Choose valid pages and a date range of at most 366 days, with calendar years from 1 to 9999.");
        }
        var pageable = PageRequest.of(page, pageSize, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var start = startDate.atStartOfDay(zoneId).toInstant();
        var end = endDate.plusDays(1).atStartOfDay(zoneId).toInstant();
        UUID storeId = storeService.getStoreId();
        return WastePageResponse.from(productId == null
                ? wasteEventRepository.findByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(storeId, start, end, pageable)
                : wasteEventRepository.findByStoreIdAndProductIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
                        storeId, productId, start, end, pageable));
    }

    private String hashPayload(CreateWasteRequest createWasteRequest) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsString(createWasteRequest).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required.", exception);
        }
    }
}
