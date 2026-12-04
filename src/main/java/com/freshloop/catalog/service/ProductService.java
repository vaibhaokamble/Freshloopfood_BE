package com.freshloop.catalog.service;

import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.catalog.response.ProductPageResponse;
import com.freshloop.catalog.response.ProductResponse;
import com.freshloop.settings.repository.StoreRepository;
import com.freshloop.shared.error.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ProductService {
    private final ProductRepository productRepository;
    private final StoreRepository storeRepository;

    private UUID getStoreId() {
        return storeRepository.findFirstByOrderByCreatedAtAscIdAsc().orElseThrow(() ->
                new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STORE_UNAVAILABLE", "Initialize the store first.")).getId();
    }
    @Transactional
    public ProductResponse createProduct(CreateProductRequest createProductRequest) {
        var product = new Product();
        product.setStoreId(getStoreId());
        product.setStockKeepingUnit(createProductRequest.stockKeepingUnit().strip().toUpperCase(Locale.ROOT));
        product.setName(createProductRequest.name().strip());
        product.setUnit(createProductRequest.unit().strip());
        product.setSellingPrice(new BigDecimal(createProductRequest.sellingPrice()).setScale(2, RoundingMode.UNNECESSARY));
        try {
            return ProductResponse.from(productRepository.saveAndFlush(product));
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
    public ProductPageResponse listProducts(String searchText, Boolean active,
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
        UUID storeId = getStoreId();
        String normalizedSearchText = searchText.strip();
        var products = active == null
                ? productRepository.findByStoreIdAndNameContainingIgnoreCaseOrStoreIdAndStockKeepingUnitContainingIgnoreCase(
                        storeId, normalizedSearchText, storeId, normalizedSearchText, pageable)
                : productRepository.findByStoreIdAndActiveAndNameContainingIgnoreCaseOrStoreIdAndActiveAndStockKeepingUnitContainingIgnoreCase(
                        storeId, active, normalizedSearchText, storeId, active, normalizedSearchText, pageable);
        return ProductPageResponse.from(products);
    }

    @Transactional(readOnly = true)
    public ProductResponse getProduct(UUID productId) {
        return productRepository.findByStoreIdAndId(getStoreId(), productId)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found."));
    }
}
