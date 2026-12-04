-- Keep numeric identifiers until every existing relationship has been mapped.
ALTER TABLE store ADD COLUMN uuid_id uuid NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE product ADD COLUMN uuid_id uuid NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE app_user ADD COLUMN uuid_id uuid NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE supplier ADD COLUMN uuid_id uuid NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE product ADD COLUMN uuid_store_id uuid;
ALTER TABLE app_user ADD COLUMN uuid_store_id uuid;
ALTER TABLE supplier ADD COLUMN uuid_store_id uuid;
UPDATE product SET uuid_store_id = store.uuid_id FROM store WHERE product.store_id = store.id;
UPDATE app_user SET uuid_store_id = store.uuid_id FROM store WHERE app_user.store_id = store.id;
UPDATE supplier SET uuid_store_id = store.uuid_id FROM store WHERE supplier.store_id = store.id;
ALTER TABLE product DROP CONSTRAINT product_store_id_fkey;
ALTER TABLE app_user DROP CONSTRAINT app_user_store_id_fkey;
ALTER TABLE supplier DROP CONSTRAINT supplier_store_id_fkey;
ALTER TABLE product DROP COLUMN id, DROP COLUMN store_id;
ALTER TABLE app_user DROP COLUMN id, DROP COLUMN store_id;
ALTER TABLE supplier DROP COLUMN id, DROP COLUMN store_id;
ALTER TABLE store DROP COLUMN id;
ALTER TABLE store RENAME COLUMN uuid_id TO id;
ALTER TABLE product RENAME COLUMN uuid_id TO id;
ALTER TABLE app_user RENAME COLUMN uuid_id TO id;
ALTER TABLE supplier RENAME COLUMN uuid_id TO id;
ALTER TABLE product RENAME COLUMN uuid_store_id TO store_id;
ALTER TABLE app_user RENAME COLUMN uuid_store_id TO store_id;
ALTER TABLE supplier RENAME COLUMN uuid_store_id TO store_id;
ALTER TABLE store ADD PRIMARY KEY (id);
ALTER TABLE product
    ADD PRIMARY KEY (id),
    ALTER COLUMN store_id SET NOT NULL,
    ADD CONSTRAINT product_store_id_fkey FOREIGN KEY (store_id) REFERENCES store,
    ADD CONSTRAINT product_store_id_sku_key UNIQUE (store_id, sku),
    ADD UNIQUE (store_id, id);
ALTER TABLE app_user
    ADD PRIMARY KEY (id),
    ALTER COLUMN store_id SET NOT NULL,
    ADD CONSTRAINT app_user_store_id_fkey FOREIGN KEY (store_id) REFERENCES store,
    ADD UNIQUE (store_id, id);
ALTER TABLE supplier
    ADD PRIMARY KEY (id),
    ALTER COLUMN store_id SET NOT NULL,
    ADD CONSTRAINT supplier_store_id_fkey FOREIGN KEY (store_id) REFERENCES store,
    ADD UNIQUE (store_id, id);
