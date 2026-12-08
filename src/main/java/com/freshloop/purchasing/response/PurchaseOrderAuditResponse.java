package com.freshloop.purchasing.response;

import com.freshloop.shared.audit.entity.AuditEvent;
import java.time.Instant;
import java.util.UUID;

public record PurchaseOrderAuditResponse(UUID id, String action, String actorLabel, Instant createdAt) {
    public static PurchaseOrderAuditResponse from(AuditEvent event, String actorLabel) {
        return new PurchaseOrderAuditResponse(event.getId(), event.getAction(), actorLabel, event.getCreatedAt());
    }
}
