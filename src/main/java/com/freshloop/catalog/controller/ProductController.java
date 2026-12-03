package com.freshloop.catalog.controller;

import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.catalog.response.ProductResponse;
import com.freshloop.catalog.service.ProductService;
import jakarta.validation.Valid;
import java.net.URI;
import java.security.Principal;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/products")
public class ProductController {
    private final ProductService productService;

    public ProductController(ProductService productService) {
        this.productService = productService;
    }

    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(Principal principal, @Valid @RequestBody CreateProductRequest request) {
        var product = productService.createProduct(principal.getName(), request);
        return ResponseEntity.created(URI.create("/api/v1/products/" + product.id())).body(product);
    }

    @GetMapping("/{productId}")
    public ProductResponse getProduct(Principal principal, @PathVariable long productId) {
        return productService.getProduct(principal.getName(), productId);
    }
}
