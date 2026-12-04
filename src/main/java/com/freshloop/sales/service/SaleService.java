package com.freshloop.sales.service;

import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.StockMovement;
import com.freshloop.inventory.repository.InventoryBatchRepository;
import com.freshloop.inventory.repository.StockMovementRepository;
import com.freshloop.sales.entity.Sale;
import com.freshloop.sales.entity.SaleAllocation;
import com.freshloop.sales.repository.SaleAllocationRepository;
import com.freshloop.sales.repository.SaleRepository;
import com.freshloop.sales.request.CreateSaleRequest;
import com.freshloop.sales.response.SaleAvailabilityResponse;
import com.freshloop.sales.response.SalePageResponse;
import com.freshloop.sales.response.SaleResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.audit.repository.DevelopmentActorRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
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
public class SaleService {
    private final StoreService storeService;
    private final ProductRepository productRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final StockMovementRepository stockMovementRepository;
    private final DevelopmentActorRepository developmentActorRepository;
    private final IdempotencyRecordRepository idempotencyRecordRepository;
    private final AuditEventRepository auditEventRepository;
    private final SaleRepository saleRepository;
    private final SaleAllocationRepository saleAllocationRepository;
    private final Clock applicationClock;
    private final ObjectMapper objectMapper;

    public record SaleResult(SaleResponse saleResponse, boolean replayed) {}

    private String hashPayload(CreateSaleRequest createSaleRequest) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(objectMapper.writeValueAsString(createSaleRequest).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) { throw new IllegalStateException("SHA-256 is required.", exception); }
    }

    private void requireActiveProduct(Product product) {
        if (!product.isActive()) throw new ApiException(HttpStatus.CONFLICT, "PRODUCT_INACTIVE", "Activate the product before recording a sale.");
    }

    @Transactional(timeout = 10)
    public SaleResult recordSale(String idempotencyKey, CreateSaleRequest createSaleRequest) {
        if (idempotencyKey == null || !idempotencyKey.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Send an Idempotency-Key header with 1 to 128 letters, digits, dots, underscores, colons or hyphens.");
        }
        UUID storeId = storeService.getStoreId();
        String payloadHash = hashPayload(createSaleRequest);
        var actor = developmentActorRepository.findByStoreIdAndUsername(storeId, "local-development-"+storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "ACTOR_UNAVAILABLE", "Initialize the development actor first."));
        var previous = idempotencyRecordRepository.findByStoreIdAndUserIdAndOperationAndRequestKey(storeId, actor.getId(), "RECORD_SALE", idempotencyKey);
        if (previous.isPresent()) {
            if (!previous.get().getPayloadHash().equals(payloadHash)) throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "This request key was used with different sale details. Retry the original details or start a new sale.");
            return new SaleResult(objectMapper.readValue(previous.get().getResponseJson(), SaleResponse.class), true);
        }
        var product = productRepository.findByIdAndStoreId(createSaleRequest.productId(), storeId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        requireActiveProduct(product);
        var recordedAt = applicationClock.instant();
        var zoneId = storeService.getStoreZoneId();
        LocalDate businessDate = recordedAt.atZone(zoneId).toLocalDate();
        BigDecimal total = product.getSellingPrice().multiply(BigDecimal.valueOf(createSaleRequest.quantity()));
        if (total.compareTo(new BigDecimal("999999999999.99")) > 0) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Sale total must be at most 999999999999.99.");
        var batches = inventoryBatchRepository.findByStoreIdAndProductIdAndStatusAndExpiresOnAfterAndAvailableQuantityGreaterThan(
                storeId, product.getId(), "ACTIVE", businessDate, 0, Sort.by("expiresOn", "receivedOn", "id"));
        long saleableQuantity = batches.stream().mapToLong(batch -> batch.getAvailableQuantity()).sum();
        if (saleableQuantity < createSaleRequest.quantity()) throw new ApiException(HttpStatus.CONFLICT, "INSUFFICIENT_STOCK", "Only "+saleableQuantity+" "+product.getUnit()+" are eligible for sale.");

        var sale = new Sale();
        sale.setStoreId(storeId);
        sale.setProductId(product.getId());
        sale.setProductName(product.getName());
        sale.setStockKeepingUnit(product.getStockKeepingUnit());
        sale.setUnit(product.getUnit());
        sale.setQuantity(createSaleRequest.quantity());
        sale.setUnitPrice(product.getSellingPrice());
        sale.setTotal(total);
        sale.setCreatedBy(actor.getId());
        sale.setCreatedAt(recordedAt);
        saleRepository.saveAndFlush(sale);
        var allocations = new ArrayList<SaleResponse.AllocationResponse>();
        long remainingQuantity = createSaleRequest.quantity();
        for (var batch : batches) {
            if (remainingQuantity == 0) break;
            long allocatedQuantity = Math.min(remainingQuantity, batch.getAvailableQuantity());
            batch.setAvailableQuantity(batch.getAvailableQuantity()-allocatedQuantity);
            inventoryBatchRepository.saveAndFlush(batch);
            var allocation = new SaleAllocation();
            allocation.setStoreId(storeId);
            allocation.setSaleId(sale.getId());
            allocation.setBatchId(batch.getId());
            allocation.setQuantity(allocatedQuantity);
            allocation.setAllocationOrder(allocations.size()+1);
            saleAllocationRepository.save(allocation);
            var movement = new StockMovement();
            movement.setStoreId(storeId);
            movement.setBatchId(batch.getId());
            movement.setSaleId(sale.getId());
            movement.setActorId(actor.getId());
            movement.setType("SALE");
            movement.setDelta(-allocatedQuantity);
            stockMovementRepository.save(movement);
            allocations.add(new SaleResponse.AllocationResponse(batch.getId().toString(), batch.getBatchCode(), allocatedQuantity));
            remainingQuantity -= allocatedQuantity;
        }
        storeService.increaseInventoryRevision(storeId);
        var saleResponse = SaleResponse.from(sale, allocations);
        String responseJson = objectMapper.writeValueAsString(saleResponse);
        var auditEvent = new AuditEvent();
        auditEvent.setStoreId(storeId);
        auditEvent.setActorId(actor.getId());
        auditEvent.setAction("RECORD_SALE");
        auditEvent.setEntityType("SALE");
        auditEvent.setEntityId(sale.getId());
        auditEvent.setAfterJson(responseJson);
        auditEventRepository.save(auditEvent);
        var retryRecord = new IdempotencyRecord();
        retryRecord.setStoreId(storeId);
        retryRecord.setUserId(actor.getId());
        retryRecord.setOperation("RECORD_SALE");
        retryRecord.setRequestKey(idempotencyKey);
        retryRecord.setPayloadHash(payloadHash);
        retryRecord.setResourceId(sale.getId());
        retryRecord.setResponseStatus(201);
        retryRecord.setResponseJson(responseJson);
        idempotencyRecordRepository.saveAndFlush(retryRecord);
        return new SaleResult(saleResponse, false);
    }

    @Transactional(readOnly = true)
    public SaleResponse getSale(UUID saleId) {
        UUID storeId = storeService.getStoreId();
        var sale = saleRepository.findByStoreIdAndId(storeId, saleId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Sale not found."));
        var allocations = saleAllocationRepository.findByStoreIdAndSaleIdOrderByAllocationOrderAsc(storeId, saleId).stream()
                .map(allocation -> new SaleResponse.AllocationResponse(allocation.getBatchId().toString(),
                        allocation.getBatch().getBatchCode(), allocation.getQuantity())).toList();
        return SaleResponse.from(sale, allocations);
    }

    @Transactional(readOnly = true)
    public SaleAvailabilityResponse getAvailability(UUID productId) {
        UUID storeId = storeService.getStoreId();
        var product = productRepository.findByStoreIdAndId(storeId, productId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        requireActiveProduct(product);
        var observedAt = applicationClock.instant();
        var zoneId = storeService.getStoreZoneId();
        LocalDate businessDate = observedAt.atZone(zoneId).toLocalDate();
        long available = inventoryBatchRepository.findByStoreIdAndProductIdAndStatusAndExpiresOnAfterAndAvailableQuantityGreaterThan(
                storeId, productId, "ACTIVE", businessDate, 0, Sort.by("expiresOn", "receivedOn", "id"))
                .stream().mapToLong(batch -> batch.getAvailableQuantity()).sum();
        return new SaleAvailabilityResponse(productId.toString(), product.getName(), product.getUnit(),
                product.getSellingPrice().toPlainString(), available, businessDate, zoneId.getId(), observedAt);
    }

    @Transactional(readOnly = true)
    public SalePageResponse listSales(UUID productId, LocalDate from, LocalDate to, int page, int size) {
        if ((from != null && (from.getYear() < 1 || from.getYear() > 9999))
                || (to != null && (to.getYear() < 1 || to.getYear() > 9999))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose calendar years from 1 to 9999.");
        }
        var zoneId = storeService.getStoreZoneId();
        LocalDate endDate = to == null ? LocalDate.now(applicationClock.withZone(zoneId)) : to;
        LocalDate startDate = from == null ? endDate.minusDays(30) : from;
        if (startDate.getYear() < 1 || endDate.getYear() > 9999 || startDate.isAfter(endDate)
                || ChronoUnit.DAYS.between(startDate, endDate) > 365 || page < 0 || size < 1
                || (long)page*Math.min(size,100) > Integer.MAX_VALUE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose valid pages and a date range of at most 366 days, with calendar years from 1 to 9999.");
        }
        var pageable = PageRequest.of(page, Math.min(size,100), Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var start = startDate.atStartOfDay(zoneId).toInstant();
        var end = endDate.plusDays(1).atStartOfDay(zoneId).toInstant();
        UUID storeId = storeService.getStoreId();
        return SalePageResponse.from(productId == null
                ? saleRepository.findByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(storeId,start,end,pageable)
                : saleRepository.findByStoreIdAndProductIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(storeId,productId,start,end,pageable));
    }
}
