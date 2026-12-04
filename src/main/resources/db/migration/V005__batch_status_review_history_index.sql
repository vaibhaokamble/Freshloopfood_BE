CREATE INDEX audit_entity_history
    ON audit_event (store_id, entity_type, entity_id, created_at DESC, id DESC);
