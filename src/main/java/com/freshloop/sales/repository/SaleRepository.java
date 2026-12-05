package com.freshloop.sales.repository;

import com.freshloop.sales.entity.Sale;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface SaleRepository extends Repository<Sale, UUID> {
    List<Sale> findAllByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
            UUID storeId, Instant from, Instant to);
    interface DemandSale {
        UUID getProductId();
        Instant getCreatedAt();
        long getQuantity();
    }

    List<DemandSale> findAllByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID storeId, Instant from, Instant to);

    Sale saveAndFlush(Sale sale);
    Optional<Sale> findByStoreIdAndId(UUID storeId, UUID saleId);
    Page<Sale> findByStoreIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID storeId, Instant from, Instant to, Pageable pageable);
    Page<Sale> findByStoreIdAndProductIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThan(
            UUID storeId, UUID productId, Instant from, Instant to, Pageable pageable);
}
