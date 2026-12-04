package com.freshloop.supplier.service;

import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import com.freshloop.supplier.entity.Supplier;
import com.freshloop.supplier.repository.SupplierRepository;
import com.freshloop.supplier.request.CreateSupplierRequest;
import com.freshloop.supplier.request.UpdateSupplierRequest;
import com.freshloop.supplier.response.SupplierPageResponse;
import com.freshloop.supplier.response.SupplierResponse;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class SupplierService {
    private final SupplierRepository supplierRepository;
    private final StoreService storeService;

    private String normalizeOptionalText(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @Transactional
    public SupplierResponse createSupplier(CreateSupplierRequest createSupplierRequest) {
        var supplier = new Supplier();
        supplier.setStoreId(storeService.getStoreId());
        supplier.setName(createSupplierRequest.name().strip());
        supplier.setContactName(normalizeOptionalText(createSupplierRequest.contactName()));
        supplier.setEmail(normalizeOptionalText(createSupplierRequest.email()));
        supplier.setPhone(normalizeOptionalText(createSupplierRequest.phone()));
        return SupplierResponse.from(supplierRepository.saveAndFlush(supplier));
    }

    @Transactional(readOnly = true)
    public SupplierPageResponse listSuppliers(String searchText, int page, int size, String sort) {
        if (page < 0 || size < 1 || searchText.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Page must be nonnegative, size must be positive, and search must be at most 100 characters.");
        }
        if (!Set.of("name", "createdAt").contains(sort)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Sort must be name or createdAt.");
        }
        int pageSize = Math.min(size, 100);
        if ((long) page * pageSize > Integer.MAX_VALUE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Requested page is too large.");
        }
        var pageable = PageRequest.of(page, pageSize, Sort.by(sort).and(Sort.by("id")));
        return SupplierPageResponse.from(supplierRepository.findByStoreIdAndNameContainingIgnoreCase(
                storeService.getStoreId(), searchText.strip(), pageable));
    }

    @Transactional
    public SupplierResponse updateSupplier(UUID supplierId, UpdateSupplierRequest updateSupplierRequest,
            Set<String> providedFields) {
        var supplier = supplierRepository.findByStoreIdAndId(storeService.getStoreId(), supplierId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Supplier not found."));
        if (supplier.getVersion() != updateSupplierRequest.version()) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Supplier changed. Reload it before updating.");
        }
        if (providedFields.contains("name")) {
            if (updateSupplierRequest.name() == null || updateSupplierRequest.name().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Supplier name is required.");
            }
            supplier.setName(updateSupplierRequest.name().strip());
        }
        if (providedFields.contains("contactName")) {
            supplier.setContactName(normalizeOptionalText(updateSupplierRequest.contactName()));
        }
        if (providedFields.contains("email")) {
            supplier.setEmail(normalizeOptionalText(updateSupplierRequest.email()));
        }
        if (providedFields.contains("phone")) {
            supplier.setPhone(normalizeOptionalText(updateSupplierRequest.phone()));
        }
        if (providedFields.contains("active")) {
            if (updateSupplierRequest.active() == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Active must be true or false.");
            }
            supplier.setActive(updateSupplierRequest.active());
        }
        return SupplierResponse.from(supplierRepository.saveAndFlush(supplier));
    }

    @Transactional(readOnly = true)
    public SupplierResponse getSupplier(UUID supplierId) {
        return supplierRepository.findByStoreIdAndId(storeService.getStoreId(), supplierId)
                .map(SupplierResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Supplier not found."));
    }

    @Transactional
    public void deleteSupplier(UUID supplierId, long version) {
        if (version < 0) throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Version must be nonnegative.");
        var supplier = supplierRepository.findSupplierByIdAndStoreId(supplierId, storeService.getStoreId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Supplier not found."));
        if (supplier.getVersion() != version) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT", "Supplier changed. Reload it before making changes.");
        }
        try {
            supplierRepository.delete(supplier);
            supplierRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, "SUPPLIER_IN_USE",
                    "This supplier has saved history and cannot be deleted. Deactivate it instead.");
        }
    }
}
