package com.freshloop.purchasing.service;

import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.purchasing.entity.PurchaseOrder;
import com.freshloop.purchasing.repository.PurchaseOrderRepository;
import com.freshloop.purchasing.request.CreatePurchaseOrderRequest;
import com.freshloop.purchasing.request.CancelPurchaseOrderRequest;
import com.freshloop.purchasing.response.PurchaseOrderResponse;
import com.freshloop.purchasing.response.PurchaseOrderAuditResponse;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.audit.entity.AuditEvent;
import com.freshloop.shared.audit.repository.AuditEventRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.idempotency.entity.IdempotencyRecord;
import com.freshloop.shared.idempotency.repository.IdempotencyRecordRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class PurchaseOrderService {
    private final StoreService stores;
    private final CurrentActorService actors;
    private final ProductRepository products;
    private final SupplierRepository suppliers;
    private final PurchaseOrderRepository orders;
    private final IdempotencyRecordRepository retries;
    private final AuditEventRepository audit;
    private final Clock clock;
    private final ObjectMapper mapper;

    public record Result(PurchaseOrderResponse order, boolean replayed) {}
    public record OrderPage(List<PurchaseOrderResponse> items, int page, int size, long totalElements, int totalPages) {}
    public record AuditPage(List<PurchaseOrderAuditResponse> items, int page, int size, long totalElements, int totalPages) {}
    private record CancellationPayload(UUID orderId, CancelPurchaseOrderRequest request) {}

    @Transactional(timeout = 10)
    public Result create(String key, CreatePurchaseOrderRequest request) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,128}"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Send a valid Idempotency-Key header.");
        UUID store = stores.getStoreId();
        var actor = actors.lockActor(store);
        var normalized = new CreatePurchaseOrderRequest(request.reference().strip().toUpperCase(Locale.ROOT),
                request.productId(), request.supplierId(), request.quantity());
        if (normalized.reference().length() > 80)
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Order reference must be at most 80 characters after conversion to uppercase.");
        String hash = hash(normalized);
        var previous = retries.findByStoreIdAndUserIdAndOperationAndRequestKey(store, actor.getId(), "CREATE_PURCHASE_ORDER", key);
        if (previous.isPresent()) {
            if (!hash.equals(previous.get().getPayloadHash()))
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "This request key was used for different order details.");
            return new Result(mapper.readValue(previous.get().getResponseJson(), PurchaseOrderResponse.class), true);
        }
        // Use the same actor → product → supplier lock order as receiving.
        var product = products.findByIdAndStoreId(normalized.productId(), store)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        var supplier = suppliers.findByIdAndStoreId(normalized.supplierId(), store)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Supplier not found."));
        if (!product.isActive() || !supplier.isActive())
            throw new ApiException(HttpStatus.CONFLICT, "CATALOG_INACTIVE", "Choose an active product and supplier.");
        if (orders.existsByStoreIdAndReference(store, normalized.reference()))
            throw duplicateReference();
        var order = new PurchaseOrder();
        order.setStoreId(store); order.setReference(normalized.reference());
        order.setProductId(product.getId()); order.setSupplierId(supplier.getId());
        order.setProductName(product.getName()); order.setSku(product.getStockKeepingUnit()); order.setUnit(product.getUnit());
        order.setSupplierName(supplier.getName()); order.setOrderedQuantity(normalized.quantity());
        order.setCreatedBy(actor.getId()); order.setCreatedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        try { orders.saveAndFlush(order); }
        catch (org.springframework.dao.DataIntegrityViolationException e) {
            // Different products can be ordered concurrently with the same reference.
            for (Throwable cause = e; cause != null; cause = cause.getCause())
                if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                        && "purchase_order_reference_unique".equals(violation.getConstraintName())) throw duplicateReference();
            throw e;
        }
        var response = PurchaseOrderResponse.from(order);
        String json = mapper.writeValueAsString(response);
        var event = new AuditEvent();
        event.setStoreId(store); event.setActorId(actor.getId()); event.setAction("CREATE_PURCHASE_ORDER");
        event.setEntityType("PURCHASE_ORDER"); event.setEntityId(order.getId()); event.setAfterJson(json);
        audit.save(event);
        var retry = new IdempotencyRecord();
        retry.setStoreId(store); retry.setUserId(actor.getId()); retry.setOperation("CREATE_PURCHASE_ORDER");
        retry.setRequestKey(key); retry.setPayloadHash(hash); retry.setResourceId(order.getId());
        retry.setResponseStatus(201); retry.setResponseJson(json); retries.saveAndFlush(retry);
        return new Result(response, false);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderResponse get(UUID id) {
        return response(orders.findByStoreIdAndId(stores.getStoreId(), id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Purchase order not found.")));
    }

    @Transactional(readOnly = true)
    public AuditPage audit(UUID id, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Use a nonnegative page and size from 1 to 100.");
        UUID storeId = stores.getStoreId();
        orders.findByStoreIdAndId(storeId, id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Purchase order not found."));
        var events = audit.findByStoreIdAndEntityTypeAndEntityIdAndActionIn(storeId, "PURCHASE_ORDER", id,
                List.of("CREATE_PURCHASE_ORDER", "CANCEL_PURCHASE_ORDER"),
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        var items = events.map(event -> PurchaseOrderAuditResponse.from(event, actors.actorLabel(event.getActorId()))).getContent();
        return new AuditPage(items, page, size, events.getTotalElements(), events.getTotalPages());
    }

    @Transactional(readOnly = true)
    public OrderPage list(int page, int size, boolean openOnly) {
        return list(page, size, openOnly, null, null);
    }

    @Transactional(readOnly = true)
    public OrderPage list(int page, int size, boolean openOnly, UUID supplierId, String status) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Use a nonnegative page and size from 1 to 100.");
        if (status != null && !List.of("OPEN", "PARTIALLY_RECEIVED", "RECEIVED", "CANCELLED").contains(status))
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Choose a valid purchase-order status.");
        var result = orders.findOrders(stores.getStoreId(), openOnly, supplierId, status,
                PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        return new OrderPage(result.map(this::response).getContent(), page, size, result.getTotalElements(), result.getTotalPages());
    }

    @Transactional(timeout = 10)
    public Result cancel(UUID id, String key, CancelPurchaseOrderRequest request) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,128}"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Send a valid Idempotency-Key header.");
        UUID store = stores.getStoreId();
        var actor = actors.lockActor(store);
        var normalized = new CancelPurchaseOrderRequest(request.reason().strip(), request.version());
        String payloadHash = hash(new CancellationPayload(id, normalized));
        var previous = retries.findByStoreIdAndUserIdAndOperationAndRequestKey(store, actor.getId(), "CANCEL_PURCHASE_ORDER", key);
        if (previous.isPresent()) {
            if (!payloadHash.equals(previous.get().getPayloadHash()))
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", "This request key was used for different cancellation details.");
            return new Result(mapper.readValue(previous.get().getResponseJson(), PurchaseOrderResponse.class), true);
        }
        // Read only the product ID before locking, so the order balance is loaded after any waiting delivery commits.
        UUID productId = orders.findProductId(store, id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Purchase order not found."));
        products.findByIdAndStoreId(productId, store)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
        var order = orders.findLockedByStoreIdAndId(store, id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Purchase order not found."));
        if (order.getCancelledAt() != null)
            throw new ApiException(HttpStatus.CONFLICT, "ORDER_CANCELLED", "This order has already been cancelled. Reload its details.");
        if (order.getReceivedQuantity() == order.getOrderedQuantity())
            throw new ApiException(HttpStatus.CONFLICT, "ORDER_FULLY_RECEIVED", "A fully received order has no remaining quantity to cancel.");
        if (order.getVersion() != normalized.version())
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "This order changed. Reload and review its remaining quantity before cancelling.");
        order.setCancelledQuantity(order.getOrderedQuantity() - order.getReceivedQuantity());
        order.setCancellationReason(normalized.reason()); order.setCancelledBy(actor.getId());
        order.setCancelledAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        orders.saveAndFlush(order);
        var result = response(order);
        String json = mapper.writeValueAsString(result);
        var event = new AuditEvent();
        event.setStoreId(store); event.setActorId(actor.getId()); event.setAction("CANCEL_PURCHASE_ORDER");
        event.setEntityType("PURCHASE_ORDER"); event.setEntityId(id); event.setAfterJson(json); audit.save(event);
        var retry = new IdempotencyRecord();
        retry.setStoreId(store); retry.setUserId(actor.getId()); retry.setOperation("CANCEL_PURCHASE_ORDER");
        retry.setRequestKey(key); retry.setPayloadHash(payloadHash); retry.setResourceId(id);
        retry.setResponseStatus(200); retry.setResponseJson(json); retries.saveAndFlush(retry);
        return new Result(result, false);
    }

    private PurchaseOrderResponse response(PurchaseOrder order) {
        return PurchaseOrderResponse.from(order, order.getCancelledBy() == null ? null : actors.actorLabel(order.getCancelledBy()));
    }

    private String hash(Object request) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsString(request).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 is required.", e); }
    }

    private ApiException duplicateReference() {
        return new ApiException(HttpStatus.CONFLICT, "DUPLICATE_ORDER_REFERENCE", "An order already uses this reference. Enter a different reference.");
    }
}
