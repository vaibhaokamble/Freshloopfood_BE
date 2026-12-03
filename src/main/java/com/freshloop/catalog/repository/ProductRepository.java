package com.freshloop.catalog.repository;

import com.freshloop.catalog.entity.Product;

import java.util.Optional;
import org.springframework.data.repository.Repository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends Repository<Product, Long> {
    Product save(Product product);
    Optional<Product> findByStoreIdAndId(long storeId, long productId);

    @Query("""
            SELECT product FROM Product product
            WHERE product.storeId = :storeId
              AND (:active IS NULL OR product.active = :active)
              AND (locate(lower(:searchText), lower(product.name)) > 0
                   OR locate(lower(:searchText), lower(product.stockKeepingUnit)) > 0)
            """)
    Page<Product> searchProducts(@Param("storeId") long storeId,
            @Param("searchText") String searchText, @Param("active") Boolean active, Pageable pageable);
}
