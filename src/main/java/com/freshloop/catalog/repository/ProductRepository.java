package com.freshloop.catalog.repository;

import com.freshloop.catalog.entity.Product;

import java.util.Optional;
import org.springframework.data.repository.Repository;

public interface ProductRepository extends Repository<Product, Long> {
    Product save(Product product);
    Optional<Product> findByStoreIdAndId(long storeId, long productId);
}
