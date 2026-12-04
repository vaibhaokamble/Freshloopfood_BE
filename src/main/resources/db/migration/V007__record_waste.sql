CREATE TABLE waste_event (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    batch_id uuid NOT NULL,
    product_id uuid NOT NULL,
    product_name varchar(120) NOT NULL,
    sku varchar(40) NOT NULL,
    unit varchar(30) NOT NULL,
    batch_code varchar(80) NOT NULL,
    quantity bigint NOT NULL CHECK (quantity BETWEEN 1 AND 1000000),
    reason varchar(20) NOT NULL CHECK (reason IN ('EXPIRED', 'DAMAGED', 'SPOILED', 'OTHER')),
    note varchar(500) CHECK (reason <> 'OTHER' OR (note IS NOT NULL AND note ~ '[^[:space:]]')),
    unit_cost_snapshot numeric(14,2) NOT NULL CHECK (unit_cost_snapshot >= 0),
    total_cost numeric(14,2) NOT NULL CHECK (total_cost = quantity * unit_cost_snapshot),
    created_by uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id, id),
    FOREIGN KEY (store_id, batch_id) REFERENCES inventory_batch(store_id, id),
    FOREIGN KEY (store_id, product_id) REFERENCES product(store_id, id),
    FOREIGN KEY (store_id, created_by) REFERENCES app_user(store_id, id)
);

ALTER TABLE stock_movement ADD COLUMN waste_event_id uuid;
ALTER TABLE stock_movement ADD CONSTRAINT movement_waste_source
    FOREIGN KEY (store_id, waste_event_id) REFERENCES waste_event(store_id, id);
ALTER TABLE stock_movement DROP CONSTRAINT movement_signed_source;
ALTER TABLE stock_movement ADD CONSTRAINT movement_signed_source CHECK (
    (type = 'RECEIPT' AND delta > 0 AND receipt_id IS NOT NULL AND sale_id IS NULL AND waste_event_id IS NULL)
    OR (type = 'SALE' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NOT NULL AND waste_event_id IS NULL)
    OR (type = 'WASTE' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NULL AND waste_event_id IS NOT NULL)
);

CREATE UNIQUE INDEX movement_waste_event_source ON stock_movement(store_id, waste_event_id)
    WHERE waste_event_id IS NOT NULL;
CREATE INDEX waste_store_history ON waste_event(store_id, created_at DESC, id DESC);
CREATE INDEX waste_product_history ON waste_event(store_id, product_id, created_at DESC, id DESC);
CREATE INDEX waste_batch ON waste_event(store_id, batch_id);
CREATE INDEX waste_actor ON waste_event(store_id, created_by);
