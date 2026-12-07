ALTER TABLE email_verification
    ADD COLUMN sent_at timestamptz,
    ADD COLUMN failed_attempts integer NOT NULL DEFAULT 0 CHECK (failed_attempts BETWEEN 0 AND 5),
    ADD COLUMN send_window_started_at timestamptz,
    ADD COLUMN sent_in_window integer NOT NULL DEFAULT 1 CHECK (sent_in_window BETWEEN 1 AND 10);

UPDATE email_verification
SET sent_at = expires_at - interval '10 minutes',
    send_window_started_at = expires_at - interval '10 minutes';

ALTER TABLE email_verification
    ALTER COLUMN sent_at SET NOT NULL,
    ALTER COLUMN send_window_started_at SET NOT NULL;

CREATE INDEX email_verification_latest_idx ON email_verification(user_id, expires_at DESC);
