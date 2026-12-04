package com.freshloop.shared.response;

public record ApiResponse<T>(int status, String message, T data) {
}
