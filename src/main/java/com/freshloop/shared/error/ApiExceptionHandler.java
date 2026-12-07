package com.freshloop.shared.error;

import java.util.List;
import jakarta.validation.ConstraintViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.MissingServletRequestParameterException;

@RestControllerAdvice
@Slf4j
public class ApiExceptionHandler {
    @ExceptionHandler(org.springframework.mail.MailException.class)
    ResponseEntity<ApiError> handleMailFailure() {
        return ResponseEntity.status(503).body(ApiError.of("MAIL_UNAVAILABLE",
                "Email delivery is unavailable. Try again later.", List.of()));
    }
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> handleApiException(ApiException exception) {
        return ResponseEntity.status(exception.getStatus())
                .body(ApiError.of(exception.getCode(), exception.getMessage(), exception.getFieldErrors()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException exception) {
        var fields = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> new ApiError.FieldError(
                        "stockKeepingUnit".equals(error.getField()) ? "sku" : error.getField(),
                        error.getDefaultMessage())).toList();
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR", "Check the request fields.", fields));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiError> handleConstraintValidation(ConstraintViolationException exception) {
        var fields = exception.getConstraintViolations().stream()
                .map(violation -> new ApiError.FieldError(violation.getPropertyPath().toString(), violation.getMessage()))
                .toList();
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR", "Check the request fields.", fields));
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ApiError> handleVersionConflict() {
        return ResponseEntity.status(409).body(ApiError.of("VERSION_CONFLICT",
                "This record changed. Reload it before updating.", List.of()));
    }

    @ExceptionHandler({PessimisticLockingFailureException.class, QueryTimeoutException.class})
    ResponseEntity<ApiError> handleInventoryBusy() {
        return ResponseEntity.status(409).body(ApiError.of("INVENTORY_BUSY",
                "Inventory is busy. Retry the same request in a moment.", List.of()));
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    ResponseEntity<ApiError> handleDatabaseUnavailable(Exception exception) {
        var error = ApiError.of("DATABASE_UNAVAILABLE", "The database is unavailable. Try again in a moment.", List.of());
        log.error("Database request {} failed ({})", error.correlationId(), exception.getClass().getSimpleName());
        return ResponseEntity.status(503).body(error);
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiError> handlePersistenceFailure(DataAccessException exception) {
        var error = ApiError.of("INTERNAL_ERROR", "The operation could not be completed. Retry the same request.", List.of());
        log.error("Persistence request {} failed", error.correlationId(), exception);
        return ResponseEntity.status(500).body(error);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    ResponseEntity<ApiError> handleMalformedInput() {
        return ResponseEntity.badRequest().body(ApiError.of("VALIDATION_ERROR",
                "Check JSON field names, value types, and URL parameters.",
                List.of()));
    }
}
