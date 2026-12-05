package com.freshloop.alert.response;

import com.freshloop.alert.entity.Alert;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record AlertResponse(UUID id, UUID batchId, String productName, String sku, String batchCode,
        LocalDate expiresOn, long quantity, String riskBand, String type, int episode, String status,
        boolean conditionActive, Instant openedAt, Instant lastSeenAt, Instant resolvedAt,
        String resolutionNote, long version) {
    public static AlertResponse from(Alert alert) {
        return new AlertResponse(alert.getId(), alert.getBatchId(), alert.getProductName(), alert.getSku(),
                alert.getBatchCode(), alert.getExpiresOn(), alert.getQuantity(), alert.getRiskBand(),
                alert.getType(), alert.getEpisode(), alert.getStatus(), alert.isConditionActive(),
                alert.getOpenedAt(), alert.getLastSeenAt(), alert.getResolvedAt(), alert.getResolutionNote(),
                alert.getVersion());
    }
}
