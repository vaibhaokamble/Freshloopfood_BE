ALTER TABLE app_user ADD COLUMN session_version bigint NOT NULL DEFAULT 0;

CREATE TABLE password_reset (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL UNIQUE REFERENCES app_user(id),
    code_hash varchar(255) NOT NULL,
    expires_at timestamptz NOT NULL,
    sent_at timestamptz NOT NULL,
    failed_attempts integer NOT NULL CHECK (failed_attempts BETWEEN 0 AND 5),
    send_window_started_at timestamptz NOT NULL,
    sent_in_window integer NOT NULL CHECK (sent_in_window BETWEEN 1 AND 10),
    used boolean NOT NULL DEFAULT false
);
