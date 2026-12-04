package com.freshloop.supplier.response;

import com.freshloop.supplier.entity.Supplier;
import java.util.List;
import org.springframework.data.domain.Page;

public record SupplierPageResponse(List<SupplierResponse> items, int page, int size,
        long totalElements, int totalPages) {
    public static SupplierPageResponse from(Page<Supplier> suppliers) {
        return new SupplierPageResponse(suppliers.getContent().stream().map(SupplierResponse::from).toList(),
                suppliers.getNumber(), suppliers.getSize(), suppliers.getTotalElements(), suppliers.getTotalPages());
    }
}
