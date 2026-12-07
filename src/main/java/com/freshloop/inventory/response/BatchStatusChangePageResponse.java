package com.freshloop.inventory.response;

import com.freshloop.shared.audit.entity.AuditEvent;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import tools.jackson.databind.ObjectMapper;

public record BatchStatusChangePageResponse(List<StatusChangeResponse> items, int page, int size,
        long totalElements, int totalPages) {
    public record StatusChangeResponse(String id, String previousStatus, String status, String reason,
            long version, String actorLabel, Instant createdAt) {
        static StatusChangeResponse from(AuditEvent auditEvent, ObjectMapper objectMapper, String actorLabel) {
            var details = objectMapper.readValue(auditEvent.getAfterJson(), BatchStatusChangeDetails.class);
            return new StatusChangeResponse(auditEvent.getId().toString(), details.previousStatus(),
                    details.status(), details.reason(), details.version(), actorLabel, auditEvent.getCreatedAt());
        }
    }

    public static BatchStatusChangePageResponse from(Page<AuditEvent> changes, ObjectMapper objectMapper,
            Function<UUID, String> actorLabel) {
        return new BatchStatusChangePageResponse(changes.getContent().stream()
                .map(change -> StatusChangeResponse.from(change, objectMapper, actorLabel.apply(change.getActorId()))).toList(), changes.getNumber(),
                changes.getSize(), changes.getTotalElements(), changes.getTotalPages());
    }
}
