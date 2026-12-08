ALTER TABLE purchase_order
    ADD COLUMN cancelled_quantity bigint NOT NULL DEFAULT 0,
    ADD COLUMN cancellation_reason varchar(500),
    ADD COLUMN cancelled_by uuid,
    ADD COLUMN cancelled_at timestamptz;

ALTER TABLE purchase_order ADD CONSTRAINT purchase_order_cancellation_state CHECK (
    (cancelled_quantity = 0 AND cancellation_reason IS NULL AND cancelled_by IS NULL AND cancelled_at IS NULL)
    OR (cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL AND cancellation_reason IS NOT NULL
        AND cancellation_reason ~ '[^[:space:]]'
        AND received_quantity < ordered_quantity
        AND cancelled_quantity = ordered_quantity - received_quantity)
);
ALTER TABLE purchase_order ADD CONSTRAINT purchase_order_cancelled_actor
    FOREIGN KEY (store_id, cancelled_by) REFERENCES app_user(store_id, id);
CREATE INDEX purchase_order_cancelling_actor ON purchase_order(store_id, cancelled_by) WHERE cancelled_by IS NOT NULL;
