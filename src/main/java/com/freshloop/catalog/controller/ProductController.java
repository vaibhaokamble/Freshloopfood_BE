package com.freshloop.catalog.controller;

import lombok.RequiredArgsConstructor;
import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.catalog.request.UpdateProductRequest;
import com.freshloop.shared.error.ApiException;
import jakarta.validation.Validator;
import jakarta.validation.ConstraintViolationException;
import java.util.Map;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.core.JacksonException;
import com.freshloop.catalog.response.ProductResponse;
import com.freshloop.catalog.service.ProductService;
import com.freshloop.catalog.service.ProductImageService;
import com.freshloop.shared.response.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.MediaType;
import org.springframework.http.CacheControl;
import com.freshloop.catalog.response.ProductPageResponse;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {
    private final ProductService productService;
    private final ProductImageService productImageService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    @GetMapping("/{productId}/image")
    public ResponseEntity<byte[]> getImage(@PathVariable UUID productId) {
        var image = productImageService.get(productId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.noStore()).body(image.bytes());
    }

    @org.springframework.web.bind.annotation.PutMapping(value = "/{productId}/image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ProductResponse>> saveImage(@PathVariable UUID productId,
            @RequestParam("file") MultipartFile file) {
        productImageService.save(productId, file);
        return ResponseEntity.ok(new ApiResponse<>(200, "Product image saved.", productService.getProduct(productId)));
    }

    @DeleteMapping("/{productId}/image")
    public ResponseEntity<ApiResponse<ProductResponse>> deleteImage(@PathVariable UUID productId) {
        productImageService.delete(productId);
        return ResponseEntity.ok(new ApiResponse<>(200, "Product image removed.", productService.getProduct(productId)));
    }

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

    @PatchMapping("/{productId}")
    public ResponseEntity<ApiResponse<ProductResponse>> updateProduct(@PathVariable UUID productId,
            @RequestBody Map<String, Object> productUpdateFields) {
        if (productUpdateFields == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "A product update object is required.");
        }
        UpdateProductRequest updateProductRequest;
        try {
            updateProductRequest = objectMapper.convertValue(productUpdateFields, UpdateProductRequest.class);
        } catch (JacksonException | IllegalArgumentException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Check product field names and value types.");
        }
        var violations = validator.validate(updateProductRequest);
        if (!violations.isEmpty()) throw new ConstraintViolationException(violations);
        var productResponse = productService.updateProduct(productId, updateProductRequest, productUpdateFields.keySet());
        return ResponseEntity.ok(new ApiResponse<>(200, "Product updated successfully.", productResponse));
    }

    @DeleteMapping("/{productId}")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(@PathVariable UUID productId, @RequestParam long version) {
        productService.deleteProduct(productId, version);
        return ResponseEntity.ok(new ApiResponse<>(200, "Product deleted successfully.", null));
    }
}
