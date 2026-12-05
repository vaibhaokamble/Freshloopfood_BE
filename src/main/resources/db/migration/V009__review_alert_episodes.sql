CREATE TABLE alert (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    product_name varchar(120) NOT NULL,
    sku varchar(40) NOT NULL,
    batch_code varchar(80) NOT NULL,
    expires_on date NOT NULL,
    quantity bigint NOT NULL CHECK (quantity >= 0),
    risk_band varchar(16) NOT NULL,
    type varchar(24) NOT NULL CHECK (type IN ('NEAR_EXPIRY','DATE_INELIGIBLE','BLOCKED_STOCK','SURPLUS')),
    episode integer NOT NULL CHECK (episode > 0),
    status varchar(16) NOT NULL CHECK (status IN ('OPEN','ACKNOWLEDGED','RESOLVED')),
    condition_active boolean NOT NULL,
    opened_at timestamptz NOT NULL,
    last_seen_at timestamptz NOT NULL,
    resolved_at timestamptz,
    resolution_note varchar(500),
    latest_run_id uuid NOT NULL,
    version bigint NOT NULL DEFAULT 0 CHECK (version >= 0),
    UNIQUE (store_id,id),
    UNIQUE (store_id,batch_id,type,episode),
    FOREIGN KEY (store_id,batch_id) REFERENCES inventory_batch(store_id,id),
    FOREIGN KEY (store_id,latest_run_id) REFERENCES analysis_run(store_id,id)
);
CREATE UNIQUE INDEX alert_active_condition ON alert(store_id,batch_id,type) WHERE condition_active;
CREATE INDEX alert_queue ON alert(store_id,condition_active,status,last_seen_at DESC,id DESC);
CREATE INDEX alert_type_queue ON alert(store_id,condition_active,type,status,last_seen_at DESC,id DESC);
CREATE INDEX alert_batch_history ON alert(store_id,batch_id,opened_at DESC,id DESC);
CREATE INDEX alert_latest_run_fk ON alert(store_id,latest_run_id);

CREATE TABLE alert_review_event (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL,
    alert_id uuid NOT NULL,
    from_status varchar(16),
    to_status varchar(16) NOT NULL CHECK (to_status IN ('OPEN','ACKNOWLEDGED','RESOLVED')),
    note varchar(500),
    actor_id uuid,
    created_at timestamptz NOT NULL,
    reason_code varchar(32) NOT NULL CHECK (reason_code IN ('CONDITION_DETECTED','MANUAL_ACKNOWLEDGMENT',
        'MANUAL_RESOLUTION','CONDITION_CLEARED')),
    FOREIGN KEY (store_id,alert_id) REFERENCES alert(store_id,id),
    FOREIGN KEY (store_id,actor_id) REFERENCES app_user(store_id,id)
);
CREATE INDEX alert_review_history ON alert_review_event(store_id,alert_id,created_at DESC,id DESC);
CREATE INDEX alert_review_actor_fk ON alert_review_event(store_id,actor_id);
