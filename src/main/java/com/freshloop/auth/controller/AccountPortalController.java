package com.freshloop.auth.controller;

import com.freshloop.auth.repository.AppUserRepository;
import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.purchasing.repository.PurchaseOrderRepository;
import com.freshloop.supplier.repository.SupplierRepository;
import com.freshloop.shared.error.ApiException;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.constraints.Min;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/portal")
public class AccountPortalController {
    private final CurrentActorService actors;
    private final AppUserRepository users;
    private final ProductRepository products;
    private final PurchaseOrderRepository orders;
    private final SupplierRepository suppliers;
    public record PortalPage<T>(List<T> items, int page, int totalPages) {}
    public record CatalogItem(String name, String sku, String unit, String price) {}
    public record SupplierOrder(String reference, String productName, String unit, long ordered,
            long received, long remaining, String status, Instant createdAt) {}

    @GetMapping("/customer/products")
    @Transactional(readOnly = true)
    public ApiResponse<PortalPage<CatalogItem>> catalog(@RequestParam(defaultValue = "0") @Min(0) int page) {
        var actor = actors.authenticatedUser().filter(value -> "CUSTOMER".equals(value.role())).orElseThrow(this::forbidden);
        var result = products.findByStoreIdAndActiveAndNameContainingIgnoreCaseOrStoreIdAndActiveAndStockKeepingUnitContainingIgnoreCase(
                actor.storeId(), true, "", actor.storeId(), true, "",
                PageRequest.of(page, 20, Sort.by("name").ascending().and(Sort.by("id"))));
        return new ApiResponse<>(200, "Store catalog.", new PortalPage<>(result.map(product ->
                new CatalogItem(product.getName(), product.getStockKeepingUnit(), product.getUnit(),
                        product.getSellingPrice().toPlainString())).getContent(), page, result.getTotalPages()));
    }

    @GetMapping("/supplier/orders")
    @Transactional(readOnly = true)
    public ApiResponse<PortalPage<SupplierOrder>> supplierOrders(@RequestParam(defaultValue = "0") @Min(0) int page) {
        var actor = actors.authenticatedUser().filter(value -> "SUPPLIER".equals(value.role())).orElseThrow(this::forbidden);
        var account = users.findById(actor.id()).filter(value -> value.getSupplierId() != null).orElseThrow(this::forbidden);
        suppliers.findByStoreIdAndId(actor.storeId(), account.getSupplierId())
                .filter(value -> value.isActive()).orElseThrow(this::forbidden);
        var result = orders.findOrders(actor.storeId(), false, account.getSupplierId(), null,
                PageRequest.of(page, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return new ApiResponse<>(200, "Your supplier orders.", new PortalPage<>(result.map(order -> {
            var response = com.freshloop.purchasing.response.PurchaseOrderResponse.from(order);
            return new SupplierOrder(response.reference(), response.productName(), response.unit(), response.orderedQuantity(),
                    response.receivedQuantity(), response.remainingQuantity(), response.status(), response.createdAt());
        }).getContent(), page, result.getTotalPages()));
    }
    private ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "This account cannot access this workspace.");
    }
}
