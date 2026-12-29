ALTER TABLE product_image
    ADD COLUMN storage_path varchar(255),
    ALTER COLUMN image_data DROP NOT NULL;

ALTER TABLE product_image
    ADD CONSTRAINT product_image_one_source
    CHECK ((image_data IS NOT NULL) <> (storage_path IS NOT NULL));
