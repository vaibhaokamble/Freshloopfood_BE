package com.freshloop.shared.error;

import java.util.List;
import java.util.UUID;

public record ApiError(String code, String message, List<FieldError> fieldErrors, String correlationId) {
    public record FieldError(String field, String message) {}

    public static ApiError of(String code, String message, List<FieldError> fieldErrors) {
        return new ApiError(code, message, fieldErrors, UUID.randomUUID().toString());
    }
}
