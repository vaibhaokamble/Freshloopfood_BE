# Functional Requirements Document

## Common behavior

The server validates every write and determines the store and actor from the authenticated session. All identifiers in a request are checked against the configured store. Required text is trimmed, blank values are rejected, and lists use bounded pagination. Validation returns field-level messages. A failed business operation leaves balances, ledger, event records, and idempotency results unchanged.

Quantities are positive whole units at input. Money is an exact nonnegative INR amount with two decimal places. Product selling price must be greater than zero. Reference timestamps are server-generated. Business dates are evaluated in the store timezone, proposed initially as Asia/Kolkata.

## REQ-01 identity and permissions

Login accepts username and password, shows a generic failure on invalid credentials, rotates the session on success, and returns the current user's role and store. Logout invalidates the session. An expired session returns 401. A valid session with insufficient permission returns 403. Browser state changes require a CSRF token.

| Capability | ADMIN | MANAGER | CLERK |
| --- | --- | --- | --- |
| Read products, suppliers, batches | Yes | Yes | Yes |
| Create/edit product or supplier | Yes | No | No |
| Receive stock | Yes | Yes | No |
| Create/read store sales | Yes | Yes | Yes |
| Read ledger, dashboard, risk | Yes | Yes | No |
| Block/unblock a batch | Yes | Yes | No |
| Review alerts or record waste | Yes | Yes | No |
| Run forecast or read audit | Yes | Yes | No |
| Edit store thresholds | Yes | No | No |

Acceptance AC-01 proves each role at the API, including a clerk calling a restricted route directly. The protected UI reflects the same matrix.

## REQ-02 catalog and supplier setup

A product has a store-unique normalized uppercase SKU, name, unit label, current selling price, and active flag. The unit describes a countable package such as packet or bottle. Existing stock keeps its original unit meaning. Unit is immutable after the first receipt. SKU is immutable after creation. Name and price can change for future display and sales.

Supplier fields are name, optional contact name, optional email, optional phone, and active flag. Supplier names need not be unique. A product or supplier referenced by history is deactivated instead of deleted. Deactivated products cannot receive new stock or be sold. Historical names may display the current catalog name, while sale unit prices remain the captured values.

AC-02 creates a product, rejects a case-insensitive duplicate SKU, creates a supplier, and verifies deactivation rules. UI search matches SKU or name.

## REQ-03 receiving a batch

The manager selects an active product and active supplier, supplies a batch code, quantity, unit cost, receipt date, and expiry date. Receipt date cannot be in the future. Expiry must be strictly after both receipt date and today's store date. Missing or ambiguous expiry requires correction before receiving. Unit cost may be zero for an explicitly free delivery.

One receipt request creates exactly one receipt, one batch with received and available quantities equal to the input, one positive RECEIPT movement, and one audit event in a single transaction. Store/product/batch-code uniqueness protects against duplicate lot entry. A future delivery of an already-used code returns 409 with a review message. Supplier re-use of lot codes across multiple deliveries requires a later receipt-line model.

Batch receipt fields and received quantity are immutable once saved. A mistaken entry requires administrative investigation and a documented migration or later controlled reversal feature. The UI must confirm product, dates, and quantity before submission. No silent history edits are allowed.

AC-03 submits once and retries with the same idempotency key. The same receipt result returns and exactly one movement exists. Invalid dates or a reused batch code produce no stock change.

## REQ-04 inventory and ledger

Physical stock is the sum of available quantities, including blocked and date-ineligible stock still physically present. Saleable stock includes only eligible batches. Never sum unlike units into a single dashboard quantity. Show per-product quantities or batch counts.

Each movement records signed delta, batch, type, source event, actor, event timestamp, and reason where needed. Balance equals the sum of signed movements for that batch. Receipts add, sale allocations subtract, and waste subtracts. Batch balance may be materialized for fast lookup, but must reconcile with its ledger.

Managers can set ACTIVE or BLOCKED with a reason. Blocking prevents sales without changing physical stock. Unblocking requires a fresh authorized review and reason. Date-ineligible status is derived at read and sale time, even if the scheduler has failed. Zero-stock batches remain visible in history.

AC-04 reconciles every batch after receipts, sales, and waste. A block preserves quantity and prevents allocation. Batch status changes are audited.

## REQ-05 sale and FEFO allocation

One request sells one product and a positive quantity. Price is read from the product on the server and captured on the sale. The clerk cannot supply a selling price. Sale total equals quantity multiplied by captured price. Stock is deducted from eligible batches ordered by expiry date, receipt date, then batch ID.

The proposed cutoff makes a batch ineligible on its recorded expiry date. This conservative demo policy requires store confirmation before operational use. Earlier eligibility still requires product handling and authorized staff checks. The app does not determine food safety from a date.

The server locks the product's inventory operations, re-evaluates eligibility, verifies sufficient total stock, creates the sale and allocations, subtracts batch balances, writes movements, and commits together. On insufficient stock it returns 409 and changes nothing. The response states requested quantity, allocated batches, captured unit price, total, and completion time.

AC-05 uses batch A=40 and batch B=35 with A expiring first. A sale of 50 allocates A=40 and B=10, leaving A=0 and B=25. A later sale of 26 fails without changing any row. An expiry-date batch and a blocked batch are skipped.

AC-06 starts with five units and sends two concurrent sales of four. Exactly one sale succeeds. Final balance is one. A double-click or timeout retry with the same idempotency key produces one sale.

## REQ-06 expiry review and baseline forecast

Near-expiry review defaults to three days. Positive-stock batches with expiry on or before today plus three days appear. Expired and blocked stock are visible with explicit status, even though eligible forecasting excludes them. A status review must never make expired stock saleable.

The lookback is the last seven complete store-local calendar days, excluding today. Start observation at the product's observation_start_date, set to its first receipt date. Zero-sale days count. Fewer than seven complete observation days gives LOW confidence. Zero observation days gives INSUFFICIENT_HISTORY and null demand/surplus fields. There is no division by zero. A seven-day zero-sale history can produce surplus estimates, labeled ZERO_RECENT_SALES for manager review.

Let D be units sold in the observation window divided by observed calendar days. Stockouts and promotions are not corrected by this baseline, and the calculation panel states that limitation. Sales are aggregated from completed sale records. Waste and receipts are excluded from demand. Current-day sales affect current quantity but do not enter historical D until the day completes.

For a single eligible batch with quantity Q and d whole days until its ineligibility date, expected sell-through = min(Q, D * d). Potential surplus = Q - expected sell-through. Keep decimal estimates and round only for display. Risk percent = 100 * surplus / Q for Q > 0. Value at risk = surplus * current selling price. This is estimated retail exposure.

For multiple eligible batches of the same product, sort in FEFO order. Maintain prior expected allocations A=0. For each batch i, compute capacity C_i=max(0, D*d_i-A), expected_i=min(Q_i,C_i), surplus_i=Q_i-expected_i, then A=A+expected_i. This gives earlier batches first claim on cumulative demand and avoids using the same expected sales twice. Blocked/date-ineligible batches do not consume A.

Example 1 uses Q=100, d=5, D=12. Expected=60, surplus=40, risk=40%, and exposure=1200.00 at price 30.00. Example 2 uses Q1=40,d1=2,Q2=60,d2=5,D=12. Expected allocations are 24 and 36. Surpluses are 16 and 24. Total expected sales are 60, not 84.

Proposed bands are NONE at 0%, LOW above 0 through 20%, MEDIUM above 20 through 50%, HIGH above 50 through 80%, CRITICAL above 80%. These labels organize operational review. Store handling rules remain separate.

AC-07 proves both examples, boundary percentages, no-history handling, zero-sales handling, and store-midnight dates. Forecasts include snapshot time, window, observation days, inputs, policy version, and batch availability used. Inventory changes make the snapshot STALE until refreshed.

## REQ-07 review and waste

An alert is uniquely identified by store, batch, and type, with a current open episode. Types are NEAR_EXPIRY, DATE_INELIGIBLE, BLOCKED_STOCK, and SURPLUS. A refreshed forecast updates an existing active alert. It does not create another alert for the same active condition.

An alert moves OPEN -> ACKNOWLEDGED -> RESOLVED or OPEN -> RESOLVED. Acknowledgment records actor/time. Manual resolution requires an outcome note. Marking a review complete leaves stock and prices unchanged. While the condition persists, a resolved alert stays resolved for that episode. When the condition clears and subsequently returns, start a new OPEN episode. System resolution records CONDITION_CLEARED. Keep all review events.

Waste entry selects one batch, positive quantity, reason code EXPIRED, DAMAGED, SPOILED, or OTHER, and optional note. OTHER requires a note. Waste can be recorded against active, blocked, or expired physical stock. Quantity cannot exceed available balance. Server-generated time is used, with no backdated entry in this release. Waste, balance deduction, negative movement, audit, and idempotency result commit together.

AC-08 proves that reviewing an alert preserves quantity. Recording waste reduces stock once, creates a distinct waste event, and leaves historical forecasts intact. Retrying a daily analysis updates active alerts without duplicates.

## REQ-08 dashboard and job status

Dashboard cards show active product count, saleable batch count, near-expiry batch count, today's recorded sales value, actual waste value for the selected date range, and unresolved alert count. Exposure is shown in INR from a single latest successful forecast generation. Mixed product units are never totaled into a generic units card.

Today's sale value uses stored sale prices and store-local date boundaries. Waste value uses captured batch unit cost at the time of waste and is explicitly labeled cost-based. Dashboard exposure uses selling-price estimates and is labeled separately. Counts link to filtered source lists. Empty data displays zero or a clear unavailable state. Stale forecast exposure displays its timestamp and warning.

A proposed daily run at 06:00 store time generates consistent snapshots and reconciles alert episodes. Admin or manager may run it manually. Last successful run, current run status, and sanitized error are visible. A failed run preserves the last complete generation.

AC-09 traces each card to its stored inputs and verifies date filters and stale-data behavior. AC-10 confirms setup and the full demonstration using the release guide.
