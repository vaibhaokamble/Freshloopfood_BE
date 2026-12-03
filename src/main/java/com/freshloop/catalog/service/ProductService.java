package com.freshloop.catalog.service;

import lombok.RequiredArgsConstructor;
import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.catalog.response.ProductResponse;
import com.freshloop.shared.error.ApiException;
import java.math.BigDecimal;
import com.freshloop.catalog.response.ProductPageResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository productRepository;
    private final JdbcClient jdbcClient;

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
    public ProductPageResponse listProducts(String username, String searchText, Boolean active,
            int page, int size, String sort) {
        if (page < 0 || size < 1 || searchText.length() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Page must be nonnegative, size must be positive, and search must be at most 100 characters.");
        }
        String sortProperty = switch (sort) {
            case "name" -> "name";
            case "sku" -> "stockKeepingUnit";
            case "createdAt" -> "createdAt";
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Sort must be name, sku, or createdAt.");
        };
        int pageSize = Math.min(size, 100);
        if ((long) page * pageSize > Integer.MAX_VALUE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Requested page is too large.");
        }
        var pageable = PageRequest.of(page, pageSize, Sort.by(sortProperty).and(Sort.by("id")));
        return ProductPageResponse.from(productRepository.searchProducts(
                membership(username).storeId(), searchText.strip(), active, pageable));
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(String username, long productId) {
        return productRepository.findByStoreIdAndId(membership(username).storeId(), productId)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
    }
}
