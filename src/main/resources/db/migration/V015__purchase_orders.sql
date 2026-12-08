CREATE TABLE purchase_order (
    id uuid PRIMARY KEY,
    store_id uuid NOT NULL REFERENCES store,
    reference varchar(80) NOT NULL CHECK (reference ~ '[^[:space:]]' AND reference = upper(btrim(reference))),
    product_id uuid NOT NULL,
    supplier_id uuid NOT NULL,
    product_name varchar(120) NOT NULL,
    sku varchar(40) NOT NULL,
    unit varchar(30) NOT NULL,
    supplier_name varchar(120) NOT NULL,
    ordered_quantity bigint NOT NULL CHECK (ordered_quantity BETWEEN 1 AND 1000000),
    received_quantity bigint NOT NULL DEFAULT 0 CHECK (received_quantity BETWEEN 0 AND ordered_quantity),
    created_by uuid NOT NULL,
    created_at timestamptz NOT NULL,
    version bigint NOT NULL DEFAULT 0,
    CONSTRAINT purchase_order_reference_unique UNIQUE (store_id, reference),
    UNIQUE (store_id, id, product_id, supplier_id),
    FOREIGN KEY (store_id, product_id) REFERENCES product(store_id, id),
    FOREIGN KEY (store_id, supplier_id) REFERENCES supplier(store_id, id),
    FOREIGN KEY (store_id, created_by) REFERENCES app_user(store_id, id)
);
CREATE INDEX purchase_order_history ON purchase_order(store_id, created_at DESC, id DESC);
CREATE INDEX purchase_order_product ON purchase_order(store_id, product_id);
CREATE INDEX purchase_order_supplier ON purchase_order(store_id, supplier_id);
CREATE INDEX purchase_order_actor ON purchase_order(store_id, created_by);

ALTER TABLE receipt ADD COLUMN purchase_order_id uuid;
ALTER TABLE receipt ADD CONSTRAINT receipt_purchase_order_source
    FOREIGN KEY (store_id, purchase_order_id, product_id, supplier_id)
    REFERENCES purchase_order(store_id, id, product_id, supplier_id);
CREATE INDEX receipt_purchase_order ON receipt(store_id, purchase_order_id) WHERE purchase_order_id IS NOT NULL;
