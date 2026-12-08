ALTER TABLE purchase_order ADD CONSTRAINT purchase_order_store_id_key UNIQUE (store_id, id);

CREATE TABLE supplier_return (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    receipt_id uuid NOT NULL,
    supplier_id uuid NOT NULL,
    purchase_order_id uuid,
    quantity bigint NOT NULL CHECK (quantity BETWEEN 1 AND 1000000),
    unit_cost numeric(14,2) NOT NULL CHECK (unit_cost >= 0),
    reason varchar(500) NOT NULL CHECK (btrim(reason) <> ''),
    created_by uuid NOT NULL,
    batch_version bigint NOT NULL CHECK (batch_version >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id, id),
    UNIQUE (store_id, id, batch_id),
    FOREIGN KEY (store_id, batch_id) REFERENCES inventory_batch(store_id, id),
    FOREIGN KEY (store_id, receipt_id) REFERENCES receipt(store_id, id),
    FOREIGN KEY (store_id, supplier_id) REFERENCES supplier(store_id, id),
    FOREIGN KEY (store_id, purchase_order_id) REFERENCES purchase_order(store_id, id),
    FOREIGN KEY (store_id, created_by) REFERENCES app_user(store_id, id)
);

CREATE INDEX supplier_return_batch_history ON supplier_return(store_id, batch_id, created_at DESC, id DESC);

ALTER TABLE stock_movement ADD COLUMN supplier_return_id uuid;
ALTER TABLE stock_movement ADD CONSTRAINT movement_supplier_return_source
    FOREIGN KEY (store_id, supplier_return_id, batch_id) REFERENCES supplier_return(store_id, id, batch_id);
ALTER TABLE stock_movement DROP CONSTRAINT movement_signed_source;
ALTER TABLE stock_movement ADD CONSTRAINT movement_signed_source CHECK (
    (type = 'RECEIPT' AND delta > 0 AND receipt_id IS NOT NULL AND sale_id IS NULL AND waste_event_id IS NULL AND stock_count_id IS NULL AND supplier_return_id IS NULL)
    OR (type = 'SALE' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NOT NULL AND waste_event_id IS NULL AND stock_count_id IS NULL AND supplier_return_id IS NULL)
    OR (type = 'WASTE' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NULL AND waste_event_id IS NOT NULL AND stock_count_id IS NULL AND supplier_return_id IS NULL)
    OR (type = 'ADJUSTMENT' AND receipt_id IS NULL AND sale_id IS NULL AND waste_event_id IS NULL AND stock_count_id IS NOT NULL AND supplier_return_id IS NULL)
    OR (type = 'SUPPLIER_RETURN' AND delta < 0 AND receipt_id IS NULL AND sale_id IS NULL AND waste_event_id IS NULL AND stock_count_id IS NULL AND supplier_return_id IS NOT NULL)
);
CREATE UNIQUE INDEX movement_supplier_return_source ON stock_movement(store_id, supplier_return_id)
    WHERE supplier_return_id IS NOT NULL;
