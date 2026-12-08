ALTER TABLE product ADD COLUMN reorder_point bigint NOT NULL DEFAULT 0 CHECK (reorder_point BETWEEN 0 AND 1000000);
ALTER TABLE risk_snapshot ADD COLUMN reorder_point bigint NOT NULL DEFAULT 0 CHECK (reorder_point BETWEEN 0 AND 1000000);
