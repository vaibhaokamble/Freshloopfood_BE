package com.freshloop.catalog.request;

import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ProductUnitValidationTest {
    @Test
    void rejectsQuantitiesAsUnitsOnCreateAndUpdate() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var validator = factory.getValidator();
            for (var unit : new String[]{"50", "50.5", "   "}) {
                assertThat(validator.validate(new CreateProductRequest("MILK", "Milk", unit, "50.00")))
                        .anyMatch(error -> error.getPropertyPath().toString().equals("unit"));
                assertThat(validator.validate(new UpdateProductRequest(null, unit, null, null, 0L)))
                        .anyMatch(error -> error.getPropertyPath().toString().equals("unit"));
            }
            for (var unit : new String[]{"packet", "bottle", "kg", "500 ml pack"}) {
                assertThat(validator.validate(new CreateProductRequest("MILK", "Milk", unit, "50.00"))).isEmpty();
            }
            assertThat(validator.validate(new UpdateProductRequest(null, null, null, null, 0L))).isEmpty();
        }
    }
}
