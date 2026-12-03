CREATE TABLE store (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name varchar(120) NOT NULL,
    timezone varchar(60) NOT NULL,
    currency char(3) NOT NULL CHECK (currency = 'INR'),
    near_expiry_days integer NOT NULL DEFAULT 3 CHECK (near_expiry_days BETWEEN 0 AND 30),
    forecast_lookback_days integer NOT NULL DEFAULT 7 CHECK (forecast_lookback_days = 7),
    inventory_revision bigint NOT NULL DEFAULT 0 CHECK (inventory_revision >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0
);

CREATE TABLE app_user (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id bigint NOT NULL REFERENCES store,
    username varchar(80) NOT NULL UNIQUE CHECK (username = lower(username)),
    password_hash varchar(255) NOT NULL,
    role varchar(16) NOT NULL CHECK (role IN ('ADMIN', 'MANAGER', 'CLERK')),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (store_id, id)
);

CREATE TABLE product (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id bigint NOT NULL REFERENCES store,
    sku varchar(40) NOT NULL CHECK (sku = upper(trim(sku)) AND sku <> ''),
    name varchar(120) NOT NULL CHECK (trim(name) <> ''),
    unit varchar(30) NOT NULL CHECK (trim(unit) <> ''),
    selling_price numeric(14,2) NOT NULL CHECK (selling_price > 0),
    active boolean NOT NULL DEFAULT true,
    observation_start_date date,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (store_id, sku),
    UNIQUE (store_id, id)
);

CREATE TABLE supplier (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id bigint NOT NULL REFERENCES store,
    name varchar(120) NOT NULL,
    contact_name varchar(120),
    email varchar(254),
    phone varchar(30),
    active boolean NOT NULL DEFAULT true,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    version bigint NOT NULL DEFAULT 0,
    UNIQUE (store_id, id)
);
