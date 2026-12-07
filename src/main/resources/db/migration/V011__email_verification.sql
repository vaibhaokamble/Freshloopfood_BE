ALTER TABLE app_user ADD COLUMN email varchar(254);
CREATE UNIQUE INDEX app_user_email_unique_idx ON app_user (email) WHERE email IS NOT NULL;

CREATE TABLE email_verification (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES app_user(id),
    code_hash varchar(255) NOT NULL,
    expires_at timestamptz NOT NULL,
    used boolean NOT NULL DEFAULT false
);

CREATE INDEX email_verification_user_active_idx
    ON email_verification (user_id) WHERE used = false;
