package com.freshloop.catalog.service;

import com.freshloop.catalog.entity.Product;
import com.freshloop.catalog.repository.ProductRepository;
import com.freshloop.catalog.request.CreateProductRequest;
import com.freshloop.settings.service.StoreService;
import com.freshloop.shared.error.ApiException;
import com.freshloop.supplier.entity.Supplier;
import com.freshloop.supplier.repository.SupplierRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ProductServiceTest {
    private final ProductRepository products = mock(ProductRepository.class);
    private final StoreService stores = mock(StoreService.class);
    private final SupplierRepository suppliers = mock(SupplierRepository.class);
    private final ProductImageService images = mock(ProductImageService.class);
    private final ProductService service = new ProductService(products, stores, suppliers, images);
    private final UUID storeId = UUID.randomUUID();

    @Test
    void rejectsInactivePreferredSupplier() {
        var supplier = new Supplier();
        supplier.setId(UUID.randomUUID());
        supplier.setActive(false);
        when(stores.getStoreId()).thenReturn(storeId);
        when(suppliers.findByStoreIdAndId(storeId, supplier.getId())).thenReturn(Optional.of(supplier));

        assertThatThrownBy(() -> service.createProduct(new CreateProductRequest(
                "MILK", "Milk", "packet", "50.00", 0L, supplier.getId(), 24L)))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> org.assertj.core.api.Assertions.assertThat(error.getCode()).isEqualTo("PREFERRED_SUPPLIER_INACTIVE"));
        verifyNoInteractions(products);
    }

    @Test
    void rejectsPreferredSupplierFromAnotherStore() {
        when(stores.getStoreId()).thenReturn(storeId);
        when(suppliers.findByStoreIdAndId(eq(storeId), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.createProduct(new CreateProductRequest(
                "MILK", "Milk", "packet", "50.00", 0L, UUID.randomUUID(), 24L)))
                .isInstanceOfSatisfying(ApiException.class,
                        error -> org.assertj.core.api.Assertions.assertThat(error.getCode()).isEqualTo("PREFERRED_SUPPLIER_INVALID"));
        verifyNoInteractions(products);
    }
}
