ALTER TABLE product
    ADD COLUMN preferred_supplier_id uuid REFERENCES supplier(id) ON DELETE SET NULL,
    ADD COLUMN default_order_quantity bigint NOT NULL DEFAULT 1
        CHECK (default_order_quantity BETWEEN 1 AND 1000000);
