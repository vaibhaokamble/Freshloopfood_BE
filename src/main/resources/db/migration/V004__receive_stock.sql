-- A disabled actor identifies local writes until session authentication is implemented.
INSERT INTO app_user (store_id, username, password_hash, role, active)
SELECT id, 'local-development-' || id::text, '!disabled!', 'ADMIN', false FROM store;

CREATE TABLE receipt (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    product_id uuid NOT NULL,
    supplier_id uuid NOT NULL,
    batch_code varchar(80) NOT NULL CHECK (btrim(batch_code) <> ''),
    quantity bigint NOT NULL CHECK (quantity BETWEEN 1 AND 1000000),
    unit_cost numeric(14,2) NOT NULL CHECK (unit_cost >= 0),
    received_on date NOT NULL,
    expires_on date NOT NULL CHECK (expires_on > received_on),
    created_by uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id, id),
    FOREIGN KEY (store_id, product_id) REFERENCES product(store_id, id),
    FOREIGN KEY (store_id, supplier_id) REFERENCES supplier(store_id, id),
    FOREIGN KEY (store_id, created_by) REFERENCES app_user(store_id, id)
);

CREATE TABLE inventory_batch (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    product_id uuid NOT NULL,
    receipt_id uuid NOT NULL,
    batch_code varchar(80) NOT NULL,
    received_on date NOT NULL,
    expires_on date NOT NULL CHECK (expires_on > received_on),
    received_quantity bigint NOT NULL CHECK (received_quantity BETWEEN 1 AND 1000000),
    available_quantity bigint NOT NULL CHECK (available_quantity BETWEEN 0 AND received_quantity),
    unit_cost numeric(14,2) NOT NULL CHECK (unit_cost >= 0),
    status varchar(16) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'BLOCKED')),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (store_id, id),
    UNIQUE (store_id, receipt_id),
    UNIQUE (store_id, product_id, batch_code),
    FOREIGN KEY (store_id, product_id) REFERENCES product(store_id, id),
    FOREIGN KEY (store_id, receipt_id) REFERENCES receipt(store_id, id)
);

CREATE TABLE stock_movement (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    batch_id uuid NOT NULL,
    delta bigint NOT NULL CHECK (delta > 0),
    type varchar(16) NOT NULL CHECK (type = 'RECEIPT'),
    receipt_id uuid NOT NULL,
    actor_id uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id, receipt_id),
    FOREIGN KEY (store_id, batch_id) REFERENCES inventory_batch(store_id, id),
    FOREIGN KEY (store_id, receipt_id) REFERENCES receipt(store_id, id),
    FOREIGN KEY (store_id, actor_id) REFERENCES app_user(store_id, id)
);

CREATE TABLE audit_event (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    actor_id uuid NOT NULL,
    action varchar(80) NOT NULL,
    entity_type varchar(40) NOT NULL,
    entity_id uuid NOT NULL,
    after_json jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    FOREIGN KEY (store_id, actor_id) REFERENCES app_user(store_id, id)
);

CREATE TABLE idempotency_record (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    user_id uuid NOT NULL,
    operation varchar(40) NOT NULL,
    request_key varchar(128) NOT NULL,
    payload_hash char(64) NOT NULL,
    resource_id uuid NOT NULL,
    response_status integer NOT NULL,
    response_json jsonb NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id, user_id, operation, request_key),
    FOREIGN KEY (store_id, user_id) REFERENCES app_user(store_id, id)
);

CREATE INDEX batch_expiry_order ON inventory_batch(store_id, expires_on, received_on, id);
CREATE INDEX batch_product_expiry_order ON inventory_batch(store_id, product_id, expires_on, received_on, id);
CREATE INDEX movement_history ON stock_movement(store_id, batch_id, created_at, id);
