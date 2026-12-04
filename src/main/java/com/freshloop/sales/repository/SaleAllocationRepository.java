package com.freshloop.sales.repository;

import com.freshloop.sales.entity.SaleAllocation;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.repository.Repository;

public interface SaleAllocationRepository extends Repository<SaleAllocation, UUID> {
    SaleAllocation save(SaleAllocation saleAllocation);
    @EntityGraph(attributePaths = "batch")
    List<SaleAllocation> findByStoreIdAndSaleIdOrderByAllocationOrderAsc(UUID storeId, UUID saleId);
}
