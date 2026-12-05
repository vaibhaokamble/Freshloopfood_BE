# Data design and integrity specification

## Implemented V010 checkpoint

V010 extends `analysis_run.trigger_type` to MANUAL or SCHEDULED and adds a partial unique index for one COMPLETE scheduled run per store and business date. The scheduler skips any date with a COMPLETE run, including a manual run. Dashboard figures are computed from existing product, batch, sale, waste, alert and risk snapshot records; V010 adds no dashboard table. The latest complete snapshot can be absent or stale while live operational totals are available.

## Conventions and ownership

Use generated UUID primary keys and UUID foreign keys. APIs serialize IDs as strings to avoid JavaScript precision loss. Business dates use DATE; audit and operation times use TIMESTAMPTZ stored as instants. Quantities use BIGINT whole counts, exposed with a maximum input of 1,000,000 per write. Currency is INR; amounts use NUMERIC(14,2), internal forecast values NUMERIC(20,6). Business service validation also bounds multiplication and aggregate values to their database precision.

Each business table includes store_id as a foreign key. Use UNIQUE(store_id,id) on referenced store-owned records and composite foreign keys (store_id,related_id) to prevent cross-store relationships. There is one seeded store in this release. Request-side ownership is always derived from the session. created_at and actor IDs are mandatory for event records. Reference rows use created_at, updated_at, and version where edited.

## Entity relationships

Store has users, products, suppliers, and an inventory revision. Product has receipts, batches, sales, and forecasts. A receipt creates one batch. A sale has many allocations, each referencing one batch. Batch has many movements and waste events. Analysis run has many risk snapshots. An alert belongs to one batch and has many review events. Each idempotency record identifies one successful write response.

## Tables and field dictionary

### store

- id UUID PK; name VARCHAR(120) required; timezone VARCHAR(60) required; currency CHAR(3) fixed to INR.
- near_expiry_days INTEGER default 3, bounded 0 through 30; forecast_lookback_days INTEGER fixed to 7 in this release.
- inventory_revision BIGINT default 0, nonnegative; created_at, updated_at; version BIGINT for settings updates.
- Update revision atomically whenever inventory, product active status, or selling price changes.

### app_user

- id UUID PK; store_id UUID FK; username VARCHAR(80) normalized lowercase and globally unique for login.
- password_hash VARCHAR(255); role VARCHAR(16) constrained to ADMIN, MANAGER, CLERK; active BOOLEAN.
- created_at, updated_at. Password hashes and session details never appear in user DTOs.
- Use framework session storage for the single instance. Restart requires a new login. Persistent session storage is a later operational choice.

### product

- id UUID PK; store_id UUID FK; sku VARCHAR(40) uppercase, unique per store; name VARCHAR(120).
- unit VARCHAR(30); selling_price NUMERIC(14,2) > 0; active BOOLEAN default true.
- observation_start_date DATE nullable until first receipt; created_at, updated_at, version BIGINT.
- SKU is immutable. Unit becomes immutable on first receipt. Historical sales capture their price separately.

### supplier

- id UUID PK; store_id UUID FK; name VARCHAR(120); contact_name VARCHAR(120) nullable.
- email VARCHAR(254) nullable; phone VARCHAR(30) nullable; active BOOLEAN; created_at, updated_at, version.
- Avoid collecting personal details beyond operational needs. Inactive supplier IDs remain valid in history.

### receipt

- id UUID PK; store_id UUID FK; product_id FK; supplier_id FK; batch_code VARCHAR(80).
- quantity BIGINT > 0; unit_cost NUMERIC(14,2) >= 0; received_on DATE; expires_on DATE.
- created_by FK app_user; created_at TIMESTAMPTZ.
- CHECK(expires_on > received_on). Today-related constraints are enforced by the service using the injected store clock. A CHECK using changing current dates would not revalidate old rows automatically.

### inventory_batch

- id UUID PK; store_id UUID FK; product_id FK; receipt_id FK unique per store; batch_code VARCHAR(80).
- received_on DATE; expires_on DATE; received_quantity BIGINT > 0; available_quantity BIGINT >= 0.
- unit_cost NUMERIC(14,2) >= 0; status VARCHAR(16) ACTIVE or BLOCKED; version BIGINT.
- UNIQUE(store_id,product_id,batch_code); CHECK(available_quantity <= received_quantity).
- Receipt fields are copied for convenient allocation and must match the immutable receipt. The service creates both in one transaction. No edit endpoint changes them.

### sale

- id UUID PK; store_id UUID FK; product_id FK; quantity BIGINT > 0; unit_price NUMERIC(14,2) > 0.
- Implemented V006 captures product_name VARCHAR(120), sku VARCHAR(40) and unit VARCHAR(30) so later catalog edits do not rewrite sale history. Quantity is bounded to 1..1,000,000. created_at is assigned from the injected server clock, also used for the store business-date cutoff.
- total NUMERIC(14,2) > 0; created_by FK; created_at TIMESTAMPTZ.
- All persisted sales are completed. Failed requests produce no sale row. CHECK(total = quantity * unit_price), with numeric-overflow validation before insertion.

### sale_allocation

- id UUID PK; store_id UUID FK; sale_id FK; batch_id FK; quantity BIGINT > 0.
- UNIQUE(store_id,sale_id,batch_id). A batch can be allocated by many sales over time.
- Implemented allocation_order INTEGER > 0 preserves the confirmed FEFO sequence; UNIQUE(store_id,sale_id,allocation_order). The sale and batch references use composite store foreign keys.
- Invariants sum(allocation.quantity for sale)=sale.quantity and batch.product_id=sale.product_id are enforced in the transaction and reconciliation tests. SQL CHECK constraints alone cannot enforce cross-row sums.

### waste_event

- id UUID PK; store_id UUID FK; batch_id FK; quantity BIGINT > 0; reason VARCHAR(20) in EXPIRED, DAMAGED, SPOILED, OTHER.
- note VARCHAR(500) nullable except for OTHER; unit_cost_snapshot NUMERIC(14,2); total_cost NUMERIC(14,2).
- created_by FK; created_at TIMESTAMPTZ. CHECK(total_cost=quantity*unit_cost_snapshot).
- Unit cost is copied from the batch. Physical disposal is recorded only after a human confirms it happened.
- V007 implements these fields plus product_id, product_name, sku, unit and batch_code snapshots. Quantity is bounded to 1..1,000,000; zero unit cost is permitted. OTHER requires a nonblank note. Cost/product facts remain readable after catalog changes. Waste history indexes cover store/time and store/product/time, with batch and actor foreign-key indexes.

### stock_movement

- id UUID PK; store_id UUID FK; batch_id FK; delta BIGINT nonzero; type VARCHAR(16) RECEIPT, SALE, WASTE.
- Implemented through V007: receipt_id, sale_id and waste_event_id nullable UUID foreign keys; actor_id FK; created_at.
- V007 enforces exactly one source: positive RECEIPT, negative SALE or negative WASTE. Sale uses UNIQUE(store_id,sale_id,batch_id) where sale_id is nonnull. Waste uses UNIQUE(store_id,waste_event_id) where waste_event_id is nonnull. Receipt uniqueness is retained. Business events and signed movements agree through transactions and reconciliation tests.
- Keep this table append-only at application level. No public update/delete routes. Reconciliation checks that batch.available_quantity equals sum(delta).

### analysis_run

- id UUID PK; store_id UUID FK; business_date DATE; triggered_by nullable user FK for scheduler; trigger_type MANUAL or SCHEDULED.
- status COMPLETE or FAILED; started_at, completed_at; input_inventory_revision BIGINT nullable for failure.
- window_start DATE; window_end_exclusive DATE; policy_version VARCHAR(40); error_code VARCHAR(80) nullable.
- A COMPLETE run and its snapshots are published together. Failed runs are recorded separately after rollback and contain no published snapshots. Manual and scheduled triggers use a nonblocking in-process lock, with the existing database store row lock protecting input revision consistency. It uses no advisory SQL. Multi-instance execution coordination remains future work.

### risk_snapshot

- id UUID PK; store_id UUID FK; run_id FK; product_id FK; batch_id FK; UNIQUE(store_id,run_id,batch_id).
- observed_days INTEGER >= 0; sales_units BIGINT >= 0; average_daily_demand NUMERIC(20,6) nullable.
- available_quantity BIGINT >= 0; days_remaining INTEGER; expected_units NUMERIC(20,6) nullable.
- surplus_units NUMERIC(20,6) nullable; risk_percent NUMERIC(9,6) nullable; retail_exposure NUMERIC(14,2) nullable.
- selling_price_snapshot NUMERIC(14,2); band NONE, LOW, MEDIUM, HIGH, CRITICAL, or UNAVAILABLE.
- confidence LOW, BASELINE, or INSUFFICIENT_HISTORY; eligibility ELIGIBLE, BLOCKED, DATE_INELIGIBLE, EMPTY.
- Date-ineligible and blocked batches have unavailable forecasting fields and can still create their corresponding review alert. They are excluded from forecast exposure totals.
- V008 captures product name/SKU/unit, activity, batch code/review state and receipt/expiry dates. It stores quantity, sales units, observed days and prior expected allocations alongside the result. Inactive products are also explicitly unavailable. Estimates use exact cumulative demand/band comparisons before snapshot rounding: quantities/demand NUMERIC(26,6), risk percent NUMERIC(9,6), retail exposure NUMERIC(22,2) and selling price NUMERIC(14,2). Rounded snapshot values are never fed back into later FEFO allocations. The earlier precisions above describe the original proposal.
- A composite (store_id,batch_id,product_id) foreign key references the immutable inventory-batch identity. This validates product membership without acquiring a catalog foreign-key lock after the store publication lock. Snapshot rows do not mutate stock or movements. Store/run/product/band indexes support filtering before pagination.

### alert and alert_review_event

- V009 alert fields are UUID id/store_id/batch_id/latest_run_id, type, episode INTEGER, status OPEN/ACKNOWLEDGED/RESOLVED, condition_active BOOLEAN, opened_at, last_seen_at, resolved_at nullable, resolution_note nullable and version BIGINT for review concurrency. Captured product name/SKU, batch code/expiry, quantity and risk band keep the queue readable after later inventory changes. latest_run_id is required and references the run that last observed or cleared the condition.
- UNIQUE(store_id,batch_id,type,episode). A partial unique index on (store_id,batch_id,type) WHERE condition_active=true ensures one active-condition episode, including one manually resolved while its condition persists.
- alert_review_event fields are id, store_id, alert_id FK, from_status nullable, to_status, note VARCHAR(500), actor_id nullable for system actions, created_at, reason_code.
- Lock the alert for state transitions. A generation detects clear conditions, sets condition_active=false, and resolves remaining open reviews. A later recurrence increments episode.
- V009 has derived repository lookups and an actor-before-alert review lock. Generation holds actor then store before alert reconciliation. Opening, refreshing, clearing and review history stay inside the generation or review transaction. A failed generation rolls back alert changes with its risk snapshots. Review changes no inventory quantity, movement or inventory revision. The store's existing near_expiry_days (default 3) determines near-expiry detection; eligible HIGH/CRITICAL forecasts trigger SURPLUS.

### audit_event and idempotency_record

- audit_event includes id, store_id, actor_id nullable for system, action VARCHAR(80), entity_type VARCHAR(40), entity_id UUID, before_json JSONB nullable, after_json JSONB nullable, reason nullable, created_at, correlation_id.
- Audit payloads explicitly select allowed business fields. Exclude passwords, tokens, session identifiers, and unnecessary contact data.
- idempotency_record includes id, store_id, user_id, operation VARCHAR(40), request_key VARCHAR(128), payload_hash CHAR(64), resource_id UUID, response_status INTEGER, response_json JSONB, created_at. The implemented schema requires the completed response fields; no unfinished reservation is persisted.
- UNIQUE(store_id,user_id,operation,request_key). A committed row must contain a resource reference and complete response. Unfinished reservation rows never commit.

## Query indexes

- product(store_id,sku) unique and product(store_id,active,id) for catalog listing.
- inventory_batch(store_id,product_id,expires_on,received_on,id) WHERE status='ACTIVE' AND available_quantity>0 for FEFO.
- inventory_batch(store_id,expires_on,id) for expiry review.
- sale(store_id,product_id,created_at) for demand; sale(store_id,created_at,id) for daily reporting.
- stock_movement(store_id,batch_id,created_at,id) for ledger.
- alert(store_id,status,last_seen_at,id) and the active-condition unique index.
- risk_snapshot(store_id,run_id,batch_id) unique; analysis_run(store_id,status,completed_at DESC).
- Add trigram search only after measuring real search needs. Use small bounded case-insensitive search initially.

## Migration sequence and data lifecycle

The implemented V005 adds audit_entity_history on audit_event(store_id, entity_type, entity_id, created_at DESC, id DESC) for scoped status-review pages. Batch reviews reuse V004's status/version and audit JSONB infrastructure; they do not alter quantity or create movements. Audit after_json stores previousStatus, status, reason, version and availableQuantity, with entity_type INVENTORY_BATCH and action BLOCK_BATCH/UNBLOCK_BATCH.

V006 creates sale and sale_allocation with immutable catalog/price snapshots and indexes for store/product history and foreign-key access. It extends the movement source constraint to negative SALE entries without rewriting receipts. RECORD_SALE audit and idempotency reuse V004. Actor -> product -> store locking matches receiving/reviews; all deductions, allocations, ledger entries, audit, revision and saved retry response commit atomically.

V007 adds waste_event and its negative movement source. RECORD_WASTE audit and retry records reuse V004. Mutable batch state is read after the product lock; disposal, deduction, movement, audit, revision and completed retry response commit together. Future analysis/alert migrations follow V007. Applied migrations are never overwritten.

V008 adds analysis_run and risk_snapshot. An internal monotonic attempt_order provides deterministic latest-attempt ordering even when the injected clock returns equal timestamps; all primary and foreign identifiers remain UUID. COMPLETE/FAILED runs include business date, revision, window and policy. Publication locks the actor before the store and reads committed inventory inputs only after obtaining the store lock. No later product lock is acquired. Read APIs use repeatable-read transactions to keep metadata and page generation aligned. A failed publication rolls back its snapshots/audit and records a separate FAILED attempt; the last successful generation remains readable. V009 adds alert and alert_review_event; V010 adds the scheduled trigger constraint.

V001 creates store, users, product, supplier and reference constraints. V002 initializes the development store. V003 converts existing identifiers to UUIDs while preserving relationships. V004 creates receiving, batch, movement, audit and idempotency infrastructure and disabled development actors. V005 adds the audit entity-history index. V006 implements sale/allocation and negative sale movements. V007 adds waste, V008 analysis/snapshots, V009 alert episodes/reviews and V010 scheduled analysis. Applied migrations are not rewritten.

V004 uses UUIDs for audit entity_id and idempotency resource_id. Its audit records contain the safe receipt response as after_json. A committed idempotency row always has resource_id, response_status and response_json. There are no persisted unfinished reservations. The actor row lock protects reservation/check concurrency while security is deferred.

Use Flyway as the schema authority and Hibernate validation rather than runtime auto-alter. Keep demo seed data separate from production migrations. Never overwrite an applied migration. Run migration and workflow tests on a new database and on the previous release snapshot. Back up before upgrades. Roll forward with a corrective migration where possible.

Preserve all inventory history throughout the demo release. No hard delete API exists for products with history or for operational events. Retention, privacy deletion, legal accounting obligations, and archival need explicit decisions before real commercial use. Use a bounded log-retention setting in development and remove synthetic personal contacts from public samples.

## Reconciliation queries to implement

1. Group movement deltas by batch and compare with available_quantity. Every difference must be zero.
2. Group allocations by sale and compare with sale.quantity.
3. Check each movement source quantity against its signed delta and corresponding product/store.
4. Find a negative batch, an allocation to a different product, or an orphan source. Each result set must be empty.
5. Compare today's revenue with sum(sale.total) over store-local instant boundaries.

Run these checks in integration tests and release rehearsal. If a mismatch is found during use, pause inventory writes, preserve logs and a backup, diagnose the source operation, and use a reviewed correction with an audit trail.
