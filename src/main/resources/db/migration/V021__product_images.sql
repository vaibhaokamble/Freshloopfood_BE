ALTER TABLE product ADD COLUMN image_version bigint NOT NULL DEFAULT 0;

CREATE TABLE product_image (
    product_id uuid PRIMARY KEY REFERENCES product(id) ON DELETE CASCADE,
    content_type varchar(20) NOT NULL,
    image_data bytea NOT NULL
);
