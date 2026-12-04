package com.freshloop.catalog.controller;

import lombok.RequiredArgsConstructor;
import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.catalog.response.ProductResponse;
import com.freshloop.catalog.service.ProductService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import com.freshloop.catalog.response.ProductPageResponse;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;

    @PostMapping
    public ResponseEntity<ApiResponse<ProductResponse>> createProduct(
            @Valid @RequestBody CreateProductRequest createProductRequest) {
        var productResponse = productService.createProduct(createProductRequest);
        var apiResponse = new ApiResponse<>(HttpStatus.CREATED.value(), "Product created successfully.", productResponse);
        return ResponseEntity.created(URI.create("/api/v1/products/" + productResponse.id())).body(apiResponse);
    }

    @GetMapping
    public ResponseEntity<ApiResponse<ProductPageResponse>> listProducts(
            @RequestParam(name = "q", defaultValue = "") String searchText,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "name") String sort) {
        var productPageResponse = productService.listProducts(searchText, active, page, size, sort);
        return ResponseEntity.ok(new ApiResponse<>(HttpStatus.OK.value(),
                "Products retrieved successfully.", productPageResponse));
    }

    @GetMapping("/{productId}")
    public ResponseEntity<ApiResponse<ProductResponse>> getProduct(@PathVariable UUID productId) {
        var productResponse = productService.getProduct(productId);
        return ResponseEntity.ok(new ApiResponse<>(HttpStatus.OK.value(),
                "Product retrieved successfully.", productResponse));
    }
}
