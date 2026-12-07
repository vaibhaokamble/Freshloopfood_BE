package com.freshloop.supplier.controller;

import com.freshloop.shared.error.ApiException;
import com.freshloop.auth.service.CurrentActorService;
import com.freshloop.shared.response.ApiResponse;
import com.freshloop.supplier.request.CreateSupplierRequest;
import com.freshloop.supplier.request.UpdateSupplierRequest;
import com.freshloop.supplier.response.SupplierPageResponse;
import com.freshloop.supplier.response.SupplierResponse;
import com.freshloop.supplier.service.SupplierService;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import java.util.Map;
import java.net.URI;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;

@RestController
@RequestMapping("/api/v1/suppliers")
@RequiredArgsConstructor
public class SupplierController {
    private final SupplierService supplierService;
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final CurrentActorService currentActorService;

    @PostMapping
    public ResponseEntity<ApiResponse<SupplierResponse>> createSupplier(
            @Valid @RequestBody CreateSupplierRequest createSupplierRequest) {
        var supplierResponse = supplierService.createSupplier(createSupplierRequest);
        return ResponseEntity.created(URI.create("/api/v1/suppliers/" + supplierResponse.id())).body(new ApiResponse<>(
                HttpStatus.CREATED.value(), "Supplier created successfully.", supplierResponse));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<SupplierPageResponse>> listSuppliers(
            @RequestParam(name = "q", defaultValue = "") String searchText,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name") String sort) {
        var supplierPageResponse = supplierService.listSuppliers(searchText, page, size, sort);
        if (currentActorService.authenticatedUser().map(user -> "CLERK".equals(user.role())).orElse(false)) {
            supplierPageResponse = new SupplierPageResponse(
                    supplierPageResponse.items().stream().map(SupplierResponse::withoutContact).toList(),
                    supplierPageResponse.page(), supplierPageResponse.size(),
                    supplierPageResponse.totalElements(), supplierPageResponse.totalPages());
        }
        return ResponseEntity.ok(new ApiResponse<>(HttpStatus.OK.value(),
                "Suppliers retrieved successfully.", supplierPageResponse));
    }

    @PatchMapping("/{supplierId}")
    public ResponseEntity<ApiResponse<SupplierResponse>> updateSupplier(@PathVariable UUID supplierId,
            @RequestBody Map<String, Object> supplierUpdateFields) {
        if (supplierUpdateFields == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "A supplier update object is required.");
        }
        UpdateSupplierRequest updateSupplierRequest;
        try {
            updateSupplierRequest = objectMapper.convertValue(supplierUpdateFields, UpdateSupplierRequest.class);
        } catch (JacksonException | IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Check supplier field names and value types.");
        }
        var violations = validator.validate(updateSupplierRequest);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        var supplierResponse = supplierService.updateSupplier(
                supplierId, updateSupplierRequest, supplierUpdateFields.keySet());
        return ResponseEntity.ok(new ApiResponse<>(HttpStatus.OK.value(),
                "Supplier updated successfully.", supplierResponse));
    }

    @GetMapping("/{supplierId}")
    public ResponseEntity<ApiResponse<SupplierResponse>> getSupplier(@PathVariable UUID supplierId) {
        return ResponseEntity.ok(new ApiResponse<>(200, "Supplier retrieved successfully.", supplierService.getSupplier(supplierId)));
    }

    @DeleteMapping("/{supplierId}")
    public ResponseEntity<ApiResponse<Void>> deleteSupplier(@PathVariable UUID supplierId, @RequestParam long version) {
        supplierService.deleteSupplier(supplierId, version);
        return ResponseEntity.ok(new ApiResponse<>(200, "Supplier deleted successfully.", null));
    }
}
