package com.freshloop.supplier.response;

import com.freshloop.supplier.entity.Supplier;
import java.time.Instant;

public record SupplierResponse(String id, String name, String contactName, String email, String phone,
        boolean active, long version, Instant createdAt, Instant updatedAt) {
    public SupplierResponse withoutContact() {
        return new SupplierResponse(id, name, null, null, null, active, version, createdAt, updatedAt);
    }
    public static SupplierResponse from(Supplier supplier) {
        return new SupplierResponse(supplier.getId().toString(), supplier.getName(), supplier.getContactName(),
                supplier.getEmail(), supplier.getPhone(), supplier.isActive(), supplier.getVersion(),
                supplier.getCreatedAt(), supplier.getUpdatedAt());
    }
}
