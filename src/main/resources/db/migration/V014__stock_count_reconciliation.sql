-- V004's checks reference two columns, so PostgreSQL assigns table-level names:
-- inventory_batch_check enforces expiry, inventory_batch_check1 enforces quantity.
ALTER TABLE inventory_batch DROP CONSTRAINT inventory_batch_check1;
ALTER TABLE inventory_batch ADD CONSTRAINT batch_physical_quantity_range
    CHECK (available_quantity BETWEEN 0 AND 1000000);

CREATE TABLE stock_count (
    id uuid PRIMARY KEY,
    store_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    previous_quantity bigint NOT NULL CHECK (previous_quantity BETWEEN 0 AND 1000000),
    counted_quantity bigint NOT NULL CHECK (counted_quantity BETWEEN 0 AND 1000000),
    delta bigint NOT NULL CHECK (delta = counted_quantity - previous_quantity),
    reason varchar(500) NOT NULL CHECK (reason ~ '[^[:space:]]'),
    actor_id uuid NOT NULL,
    created_at timestamptz NOT NULL,
    batch_version bigint NOT NULL CHECK (batch_version >= 0),
    UNIQUE (store_id, id),
    UNIQUE (store_id, id, batch_id),
    FOREIGN KEY (store_id, batch_id) REFERENCES inventory_batch(store_id, id),
    FOREIGN KEY (store_id, actor_id) REFERENCES app_user(store_id, id)
);
CREATE INDEX stock_count_batch_history ON stock_count(store_id, batch_id, created_at DESC, id DESC);

ALTER TABLE stock_movement ADD COLUMN stock_count_id uuid;
ALTER TABLE stock_movement ADD CONSTRAINT movement_count_source
    FOREIGN KEY (store_id, stock_count_id, batch_id) REFERENCES stock_count(store_id, id, batch_id);
ALTER TABLE stock_movement DROP CONSTRAINT movement_signed_source;
ALTER TABLE stock_movement ADD CONSTRAINT movement_signed_source CHECK (
    (type = 'RECEIPT' AND delta > 0 AND receipt_id IS NOT NULL AND sale_id IS NULL AND waste_event_id IS NULL AND stock_count_id IS NULL)
    OR (type = 'SALE' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NOT NULL AND waste_event_id IS NULL AND stock_count_id IS NULL)
    OR (type = 'WASTE' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NULL AND waste_event_id IS NOT NULL AND stock_count_id IS NULL)
    OR (type = 'ADJUSTMENT' AND receipt_id IS NULL AND sale_id IS NULL AND waste_event_id IS NULL AND stock_count_id IS NOT NULL)
);
CREATE UNIQUE INDEX movement_stock_count_source ON stock_movement(store_id, stock_count_id)
    WHERE stock_count_id IS NOT NULL;
