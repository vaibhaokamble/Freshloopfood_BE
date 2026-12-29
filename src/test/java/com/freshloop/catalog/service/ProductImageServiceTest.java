package com.freshloop.catalog.service;

import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ProductImageServiceTest {
    private final ProductRepository products = mock(ProductRepository.class);
    private final StoreService stores = mock(StoreService.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ProductImageStorage storage = mock(ProductImageStorage.class);
    private final ProductImageService service = new ProductImageService(products, stores, jdbc, storage);
    private final UUID storeId = UUID.randomUUID();
    private final UUID productId = UUID.randomUUID();

    @Test
    void savesImageOnlyForProductInCurrentStore() {
        var product = new Product();
        when(stores.getStoreId()).thenReturn(storeId);
        when(products.findByIdAndStoreId(productId, storeId)).thenReturn(Optional.of(product));
        var image = new MockMultipartFile("file", "milk.jpg", "image/jpeg",
                new byte[] {(byte) 0xff, (byte) 0xd8, (byte) 0xff, 1});

        service.save(productId, image);

        assertThat(product.getImageVersion()).isEqualTo(1);
        verify(storage).upload(startsWith("stores/" + storeId + "/products/" + productId + "/"),
                eq("image/jpeg"), any(byte[].class));
        verify(jdbc).update(any(String.class), eq(productId), eq("image/jpeg"), any(String.class));
        verify(products).saveAndFlush(product);
    }

    @Test
    void rejectsImageForProductInAnotherStore() {
        when(stores.getStoreId()).thenReturn(storeId);
        when(products.findByIdAndStoreId(productId, storeId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.save(productId,
                new MockMultipartFile("file", "milk.jpg", "image/jpeg", new byte[] {1})))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(jdbc);
        verifyNoInteractions(storage);
    }

    @Test
    void rejectsInvalidImageBytes() {
        when(stores.getStoreId()).thenReturn(storeId);
        when(products.findByIdAndStoreId(productId, storeId)).thenReturn(Optional.of(new Product()));

        assertThatThrownBy(() -> service.save(productId,
                new MockMultipartFile("file", "fake.jpg", "image/jpeg", new byte[] {1, 2, 3})))
                .isInstanceOf(ApiException.class);
        verifyNoInteractions(jdbc);
        verifyNoInteractions(storage);
    }
}
