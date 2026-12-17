ALTER TABLE app_user DROP CONSTRAINT app_user_role_check;
ALTER TABLE app_user ADD CONSTRAINT app_user_role_check
    CHECK (role IN ('ADMIN', 'MANAGER', 'CLERK', 'SUPPLIER', 'CUSTOMER'));
ALTER TABLE app_user ADD COLUMN supplier_id uuid;
ALTER TABLE app_user ADD COLUMN access_revoked boolean NOT NULL DEFAULT false;
ALTER TABLE app_user ADD CONSTRAINT app_user_supplier_store_fk
    FOREIGN KEY (store_id, supplier_id) REFERENCES supplier(store_id, id);
ALTER TABLE app_user ADD CONSTRAINT app_user_supplier_role_check
    CHECK ((role = 'SUPPLIER') = (supplier_id IS NOT NULL));

CREATE TABLE account_invitation (
    id uuid PRIMARY KEY,
    store_id uuid NOT NULL REFERENCES store(id),
    email varchar(254) NOT NULL,
    role varchar(16) NOT NULL CHECK (role IN ('MANAGER', 'CLERK', 'SUPPLIER')),
    supplier_id uuid,
    token_hash varchar(64) NOT NULL UNIQUE,
    expires_at timestamptz NOT NULL,
    used boolean NOT NULL DEFAULT false,
    created_by uuid NOT NULL,
    created_at timestamptz NOT NULL,
    FOREIGN KEY (store_id, created_by) REFERENCES app_user(store_id, id),
    FOREIGN KEY (store_id, supplier_id) REFERENCES supplier(store_id, id),
    CHECK ((role = 'SUPPLIER') = (supplier_id IS NOT NULL))
);
CREATE INDEX account_invitation_store_created_idx ON account_invitation(store_id, created_at DESC);
CREATE INDEX app_user_store_username_idx ON app_user(store_id, username);
