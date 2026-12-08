package com.freshloop.catalog.request;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ProductReorderDefaultsTest {
    @Test
    void legacyCreateRequestDefaultsOrderQuantityAndKeepsSupplierOptional() {
        var request = new CreateProductRequest("MILK", "Milk", "packet", "50.00");

        assertThat(request.preferredSupplierId()).isNull();
        assertThat(request.defaultOrderQuantity()).isEqualTo(1L);
    }

    @Test
    void extendedCreateRequestCarriesSupplierAndQuantity() {
        var supplierId = UUID.randomUUID();
        var request = new CreateProductRequest("MILK", "Milk", "packet", "50.00", 5L, supplierId, 24L);

        assertThat(request.preferredSupplierId()).isEqualTo(supplierId);
        assertThat(request.defaultOrderQuantity()).isEqualTo(24L);
    }
}
