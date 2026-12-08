package com.freshloop.inventory.service;

import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.inventory.entity.StockCount;
import com.freshloop.inventory.entity.StockMovement;
import com.freshloop.inventory.repository.*;
import com.freshloop.inventory.request.CreateStockCountRequest;
import com.freshloop.inventory.response.StockCountResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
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
public class StockCountService {
    private static final String OPERATION = "RECONCILE_STOCK";
    private final StoreService storeService;
    private final CurrentActorService actors;
    private final ProductRepository products;
    private final InventoryBatchRepository batches;
    private final StockCountRepository counts;
    private final StockMovementRepository movements;
    private final AuditEventRepository audit;
    private final IdempotencyRecordRepository retries;
    private final Clock clock;
    private final ObjectMapper mapper;

    public record Result(StockCountResponse count, boolean replayed) {}
    public record CountPage(List<StockCountResponse> items, int page, int size, long totalElements, int totalPages) {}
    public record Payload(UUID batchId, CreateStockCountRequest request) {}

    @Transactional(timeout = 10)
    public Result reconcile(UUID batchId, String key, CreateStockCountRequest request) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,128}"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Send a valid Idempotency-Key header.");
        UUID storeId = storeService.getStoreId();
        var actor = actors.lockActor(storeId);
        var normalized = new CreateStockCountRequest(request.countedQuantity(), request.reason().strip(), request.version());
        String hash = hash(new Payload(batchId, normalized));
        var previous = retries.findByStoreIdAndUserIdAndOperationAndRequestKey(storeId, actor.getId(), OPERATION, key);
        if (previous.isPresent()) {
            if (!previous.get().getPayloadHash().equals(hash))
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "Retry the original count or start a new stock count.");
            return new Result(mapper.readValue(previous.get().getResponseJson(), StockCountResponse.class), true);
        }
        var reference = batches.findReferenceByStoreIdAndId(storeId, batchId).orElseThrow(this::notFound);
        products.findByIdAndStoreId(reference.getProductId(), storeId).orElseThrow(this::notFound);
        var batch = batches.findByStoreIdAndId(storeId, batchId).orElseThrow(this::notFound);
        if (batch.getVersion() != normalized.version())
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Stock changed since you opened this batch. Reload and count again.");
        long before = batch.getAvailableQuantity();
        long delta = normalized.countedQuantity() - before;
        batch.setAvailableQuantity(normalized.countedQuantity());
        batches.saveAndFlush(batch);

        var count = new StockCount();
        count.setStoreId(storeId);
        count.setBatchId(batchId);
        count.setPreviousQuantity(before);
        count.setCountedQuantity(normalized.countedQuantity());
        count.setDelta(delta);
        count.setReason(normalized.reason());
        count.setActorId(actor.getId());
        count.setCreatedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        count.setBatchVersion(batch.getVersion());
        counts.saveAndFlush(count);

        var movement = new StockMovement();
        movement.setStoreId(storeId);
        movement.setBatchId(batchId);
        movement.setStockCountId(count.getId());
        movement.setType("ADJUSTMENT");
        movement.setDelta(delta);
        movement.setActorId(actor.getId());
        movements.save(movement);
        if (delta != 0) storeService.increaseInventoryRevision(storeId);

        var response = StockCountResponse.from(count, actors.actorLabel(actor.getId()));
        String json = mapper.writeValueAsString(response);
        var event = new AuditEvent();
        event.setStoreId(storeId);
        event.setActorId(actor.getId());
        event.setAction(OPERATION);
        event.setEntityType("STOCK_COUNT");
        event.setEntityId(count.getId());
        event.setAfterJson(json);
        audit.save(event);

        var retry = new IdempotencyRecord();
        retry.setStoreId(storeId);
        retry.setUserId(actor.getId());
        retry.setOperation(OPERATION);
        retry.setRequestKey(key);
        retry.setPayloadHash(hash);
        retry.setResourceId(count.getId());
        retry.setResponseStatus(201);
        retry.setResponseJson(json);
        retries.saveAndFlush(retry);
        return new Result(response, false);
    }

    @Transactional(readOnly = true)
    public CountPage history(UUID batchId, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose a valid page and size from 1 to 100.");
        var storeId = storeService.getStoreId();
        batches.findReferenceByStoreIdAndId(storeId, batchId).orElseThrow(this::notFound);
        var rows = counts.findByStoreIdAndBatchId(storeId, batchId,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new CountPage(rows.map(row -> StockCountResponse.from(row, actors.actorLabel(row.getActorId()))).getContent(),
                rows.getNumber(), rows.getSize(), rows.getTotalElements(), rows.getTotalPages());
    }

    private String hash(Payload payload) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsString(payload).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) { throw new IllegalStateException(exception); }
    }
    private ApiException notFound() { return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Batch or product not found."); }
}
