package com.freshloop.inventory.response;

public record BatchStatusChangeDetails(String previousStatus, String status, String reason,
        long version, long availableQuantity) {
}
