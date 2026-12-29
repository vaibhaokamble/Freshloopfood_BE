-- V018 added reorder points and the analysis service emits LOW_STOCK episodes.
-- Keep the original migration immutable and bring the alert constraint in line
-- with the existing application enum on both new and upgraded databases.
ALTER TABLE alert DROP CONSTRAINT alert_type_check;
ALTER TABLE alert ADD CONSTRAINT alert_type_check
    CHECK (type IN ('NEAR_EXPIRY', 'DATE_INELIGIBLE', 'BLOCKED_STOCK', 'SURPLUS', 'LOW_STOCK'));

-- Empty batches also participate in the existing reorder analysis. A zero
-- physical balance is valid and must not roll back the published generation.
ALTER TABLE risk_snapshot DROP CONSTRAINT risk_snapshot_quantity_check;
ALTER TABLE risk_snapshot ADD CONSTRAINT risk_snapshot_quantity_check CHECK (quantity >= 0);
