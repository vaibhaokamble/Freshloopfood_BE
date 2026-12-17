package com.freshloop.catalog.service;

import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import java.io.IOException;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class ProductImageService {
    private static final int MAX_IMAGE_BYTES = 2 * 1024 * 1024;
    private final ProductRepository products;
    private final StoreService stores;
    private final JdbcTemplate jdbc;

    public record ImageData(String contentType, byte[] bytes) { }

    @Transactional(readOnly = true)
    public ImageData get(UUID productId) {
        requireProduct(productId);
        ImageData image = jdbc.query(
                "SELECT content_type, image_data FROM product_image WHERE product_id = ?",
                result -> result.next() ? new ImageData(result.getString(1), result.getBytes(2)) : null,
                productId);
        if (image == null) throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product image not found.");
        return image;
    }

    @Transactional
    public void save(UUID productId, MultipartFile file) {
        var product = products.findByIdAndStoreId(productId, stores.getStoreId())
                .orElseThrow(this::notFound);
        if (file == null || file.isEmpty() || file.getSize() > MAX_IMAGE_BYTES) {
            throw invalidImage();
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException exception) {
            throw invalidImage();
        }
        String contentType = file.getContentType();
        if (!validImage(contentType, bytes)) throw invalidImage();
        jdbc.update("INSERT INTO product_image (product_id, content_type, image_data) VALUES (?, ?, ?) "
                + "ON CONFLICT (product_id) DO UPDATE SET content_type = EXCLUDED.content_type, image_data = EXCLUDED.image_data",
                productId, contentType, bytes);
        product.setImageVersion(product.getImageVersion() + 1);
        products.saveAndFlush(product);
    }

    @Transactional
    public void delete(UUID productId) {
        var product = products.findByIdAndStoreId(productId, stores.getStoreId())
                .orElseThrow(this::notFound);
        if (product.getImageVersion() == 0) return;
        jdbc.update("DELETE FROM product_image WHERE product_id = ?", productId);
        product.setImageVersion(0);
        products.saveAndFlush(product);
    }

    private void requireProduct(UUID productId) {
        if (products.findByStoreIdAndId(stores.getStoreId(), productId).isEmpty()) throw notFound();
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Product not found.");
    }

    private ApiException invalidImage() {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE",
                "Choose a JPG, PNG or WebP image smaller than 2 MB after resizing.");
    }

    private boolean validImage(String type, byte[] bytes) {
        if (bytes.length == 0 || bytes.length > MAX_IMAGE_BYTES) return false;
        return switch (type == null ? "" : type) {
            case "image/jpeg" -> bytes.length >= 3 && (bytes[0] & 255) == 0xff
                    && (bytes[1] & 255) == 0xd8 && (bytes[2] & 255) == 0xff;
            case "image/png" -> bytes.length >= 8 && (bytes[0] & 255) == 0x89
                    && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G';
            case "image/webp" -> bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I'
                    && bytes[2] == 'F' && bytes[3] == 'F' && bytes[8] == 'W'
                    && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P';
            default -> false;
        };
    }
}
