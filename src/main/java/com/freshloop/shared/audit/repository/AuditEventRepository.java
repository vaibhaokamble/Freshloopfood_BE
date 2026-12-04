package com.freshloop.shared.audit.repository;

import com.freshloop.shared.audit.entity.AuditEvent;
import java.util.UUID;
import java.util.Collection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

public interface AuditEventRepository extends Repository<AuditEvent, UUID> {
    AuditEvent save(AuditEvent auditEvent);
    Page<AuditEvent> findByStoreIdAndEntityTypeAndEntityIdAndActionIn(UUID storeId, String entityType,
            UUID entityId, Collection<String> actions, Pageable pageable);
}
