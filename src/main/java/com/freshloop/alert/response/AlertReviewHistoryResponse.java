package com.freshloop.alert.response;

import com.freshloop.alert.entity.AlertReviewEvent;
import java.time.Instant;
import java.util.List;

public record AlertReviewHistoryResponse(List<Item> items, int page, int size, long totalElements, int totalPages) {
    public record Item(String fromStatus, String toStatus, String note, String actor, Instant createdAt,
            String reasonCode) {
        public static Item from(AlertReviewEvent event) {
            return new Item(event.getFromStatus(), event.getToStatus(), event.getNote(),
                    event.getActorId() == null ? "System" : "Local development",
                    event.getCreatedAt(), event.getReasonCode());
        }
    }
}
