package com.freshloop.alert.response;

import com.freshloop.alert.entity.AlertReviewEvent;
import java.time.Instant;
import java.util.List;

public record AlertReviewHistoryResponse(List<Item> items, int page, int size, long totalElements, int totalPages) {
    public record Item(String fromStatus, String toStatus, String note, String actor, Instant createdAt,
            String reasonCode) {
        public static Item from(AlertReviewEvent event, String actorLabel) {
            return new Item(event.getFromStatus(), event.getToStatus(), event.getNote(),
                    actorLabel,
                    event.getCreatedAt(), event.getReasonCode());
        }
    }
}
