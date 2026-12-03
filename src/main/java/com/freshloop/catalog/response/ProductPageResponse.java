package com.freshloop.catalog.response;

import java.util.List;
import org.springframework.data.domain.Page;
import com.freshloop.catalog.entity.Product;

public record ProductPageResponse(List<ProductResponse> items, int page, int size,
        long totalElements, int totalPages) {
    public static ProductPageResponse from(Page<Product> products) {
        return new ProductPageResponse(products.getContent().stream().map(ProductResponse::from).toList(),
                products.getNumber(), products.getSize(), products.getTotalElements(), products.getTotalPages());
    }
}
