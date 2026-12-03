package com.freshloop.catalog.service;

import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.catalog.response.ProductResponse;
import com.freshloop.shared.error.ApiException;
import java.math.BigDecimal;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {
    private final ProductRepository productRepository;
    private final JdbcClient jdbcClient;

    public ProductService(ProductRepository productRepository, JdbcClient jdbcClient) {
        this.productRepository = productRepository;
        this.jdbcClient = jdbcClient;
    }

    private record StoreMembership(long storeId, String role) {}

    private StoreMembership membership(String username) {
        return jdbcClient.sql("SELECT store_id, role FROM app_user WHERE username = ? AND active")
                .param(username)
                .query((row, index) -> new StoreMembership(row.getLong("store_id"), row.getString("role")))
                .optional().orElseThrow(() -> new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied."));
    }

    @Transactional
    public ProductResponse createProduct(String username, CreateProductRequest request) {
        var membership = membership(username);
        if (!"ADMIN".equals(membership.role())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Administrator access is required.");
        }
        var product = new Product(membership.storeId(), request.stockKeepingUnit(), request.name(),
                request.unit(), new BigDecimal(request.sellingPrice()));
        try {
            return ProductResponse.from(productRepository.save(product));
        } catch (DataIntegrityViolationException exception) {
            for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
                if (cause instanceof ConstraintViolationException violation
                        && "product_store_id_sku_key".equals(violation.getConstraintName())) {
                    throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_SKU", "This SKU already exists in the store.");
                }
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(String username, long productId) {
        return productRepository.findByStoreIdAndId(membership(username).storeId(), productId)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
    }
}
