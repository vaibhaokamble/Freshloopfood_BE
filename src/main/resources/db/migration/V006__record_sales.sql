CREATE TABLE sale (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    product_id uuid NOT NULL,
    product_name varchar(120) NOT NULL,
    sku varchar(40) NOT NULL,
    unit varchar(30) NOT NULL,
    quantity bigint NOT NULL CHECK (quantity BETWEEN 1 AND 1000000),
    unit_price numeric(14,2) NOT NULL CHECK (unit_price > 0),
    total numeric(14,2) NOT NULL CHECK (total > 0 AND total = quantity * unit_price),
    created_by uuid NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id,id),
    FOREIGN KEY (store_id,product_id) REFERENCES product(store_id,id),
    FOREIGN KEY (store_id,created_by) REFERENCES app_user(store_id,id)
);

CREATE TABLE sale_allocation (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    sale_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    quantity bigint NOT NULL CHECK (quantity BETWEEN 1 AND 1000000),
    allocation_order integer NOT NULL CHECK (allocation_order > 0),
    UNIQUE (store_id,id),
    UNIQUE (store_id,sale_id,batch_id),
    UNIQUE (store_id,sale_id,allocation_order),
    FOREIGN KEY (store_id,sale_id) REFERENCES sale(store_id,id),
    FOREIGN KEY (store_id,batch_id) REFERENCES inventory_batch(store_id,id)
);

ALTER TABLE stock_movement DROP CONSTRAINT stock_movement_delta_check;
ALTER TABLE stock_movement DROP CONSTRAINT stock_movement_type_check;
ALTER TABLE stock_movement ALTER COLUMN receipt_id DROP NOT NULL;
ALTER TABLE stock_movement ADD COLUMN sale_id uuid;
ALTER TABLE stock_movement ADD CONSTRAINT movement_sale_source
    FOREIGN KEY (store_id,sale_id) REFERENCES sale(store_id,id);
ALTER TABLE stock_movement ADD CONSTRAINT movement_signed_source CHECK (
    (type='RECEIPT' AND delta>0 AND receipt_id IS NOT NULL AND sale_id IS NULL)
    OR (type='SALE' AND delta<0 AND receipt_id IS NULL AND sale_id IS NOT NULL)
);

CREATE UNIQUE INDEX movement_sale_batch_source ON stock_movement(store_id,sale_id,batch_id) WHERE sale_id IS NOT NULL;
CREATE INDEX sale_store_history ON sale(store_id,created_at DESC,id DESC);
CREATE INDEX sale_product_history ON sale(store_id,product_id,created_at DESC,id DESC);
CREATE INDEX sale_actor ON sale(store_id,created_by);
CREATE INDEX allocation_batch ON sale_allocation(store_id,batch_id);
