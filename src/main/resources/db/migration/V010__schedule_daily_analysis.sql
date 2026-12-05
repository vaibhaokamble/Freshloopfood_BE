ALTER TABLE analysis_run DROP CONSTRAINT analysis_run_trigger_type_check;
ALTER TABLE analysis_run ADD CONSTRAINT analysis_run_trigger_type_check
    CHECK (trigger_type IN ('MANUAL','SCHEDULED'));
CREATE UNIQUE INDEX analysis_run_one_scheduled_success_per_day
    ON analysis_run(store_id,business_date)
    WHERE trigger_type = 'SCHEDULED' AND status = 'COMPLETE';
