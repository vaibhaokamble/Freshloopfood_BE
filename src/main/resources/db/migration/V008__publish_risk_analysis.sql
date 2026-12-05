CREATE TABLE analysis_run (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL REFERENCES store,
    attempt_order bigint GENERATED ALWAYS AS IDENTITY,
    triggered_by uuid NOT NULL,
    trigger_type varchar(16) NOT NULL CHECK (trigger_type = 'MANUAL'),
    status varchar(16) NOT NULL CHECK (status IN ('COMPLETE','FAILED')),
    business_date date NOT NULL,
    input_revision bigint NOT NULL CHECK (input_revision >= 0),
    started_at timestamptz NOT NULL,
    completed_at timestamptz NOT NULL,
    window_start date NOT NULL,
    window_end_exclusive date NOT NULL,
    policy_version varchar(40) NOT NULL,
    batch_count integer NOT NULL CHECK (batch_count >= 0),
    error_code varchar(80),
    UNIQUE (store_id,id),
    FOREIGN KEY (store_id,triggered_by) REFERENCES app_user(store_id,id),
    CHECK (window_end_exclusive = business_date AND window_start = business_date - 7),
    CHECK ((status = 'COMPLETE' AND error_code IS NULL)
        OR (status = 'FAILED' AND error_code IS NOT NULL AND batch_count = 0))
);
CREATE INDEX analysis_run_latest ON analysis_run(store_id,attempt_order DESC);
CREATE INDEX analysis_run_latest_status ON analysis_run(store_id,status,attempt_order DESC);

-- Reference the batch and its product together without locking a catalog row during publication.
ALTER TABLE inventory_batch ADD UNIQUE (store_id,id,product_id);

CREATE TABLE risk_snapshot (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    store_id uuid NOT NULL,
    run_id uuid NOT NULL,
    batch_id uuid NOT NULL,
    product_id uuid NOT NULL,
    product_name varchar(120) NOT NULL,
    sku varchar(40) NOT NULL,
    unit varchar(30) NOT NULL,
    product_active boolean NOT NULL,
    batch_code varchar(80) NOT NULL,
    batch_status varchar(16) NOT NULL CHECK (batch_status IN ('ACTIVE','BLOCKED')),
    received_on date NOT NULL,
    expires_on date NOT NULL,
    quantity bigint NOT NULL CHECK (quantity > 0),
    days_remaining integer NOT NULL,
    observation_start_date date,
    observed_days integer NOT NULL CHECK (observed_days BETWEEN 0 AND 7),
    sales_units bigint NOT NULL CHECK (sales_units >= 0),
    selling_price numeric(14,2) NOT NULL CHECK (selling_price > 0),
    average_daily_demand numeric(26,6),
    prior_expected_units numeric(26,6),
    expected_units numeric(26,6),
    surplus_units numeric(26,6),
    risk_percent numeric(9,6),
    retail_exposure numeric(22,2),
    band varchar(16) NOT NULL CHECK (band IN ('NONE','LOW','MEDIUM','HIGH','CRITICAL','UNAVAILABLE')),
    confidence varchar(24) NOT NULL CHECK (confidence IN ('INSUFFICIENT_HISTORY','LOW','BASELINE')),
    eligibility varchar(24) NOT NULL CHECK (eligibility IN ('ELIGIBLE','BLOCKED','DATE_INELIGIBLE','PRODUCT_INACTIVE')),
    reason varchar(32),
    FOREIGN KEY (store_id,run_id) REFERENCES analysis_run(store_id,id),
    FOREIGN KEY (store_id,batch_id,product_id) REFERENCES inventory_batch(store_id,id,product_id),
    UNIQUE (store_id,run_id,batch_id),
    CHECK ((band = 'UNAVAILABLE' AND expected_units IS NULL AND surplus_units IS NULL
            AND risk_percent IS NULL AND retail_exposure IS NULL AND reason IS NOT NULL)
        OR (band <> 'UNAVAILABLE' AND expected_units IS NOT NULL AND surplus_units IS NOT NULL
            AND risk_percent BETWEEN 0 AND 100 AND retail_exposure IS NOT NULL))
);
CREATE INDEX risk_snapshot_review ON risk_snapshot(store_id,run_id,expires_on,received_on,batch_id);
CREATE INDEX risk_snapshot_product ON risk_snapshot(store_id,run_id,product_id,expires_on,received_on,batch_id);
CREATE INDEX risk_snapshot_band ON risk_snapshot(store_id,run_id,band,expires_on,received_on,batch_id);
