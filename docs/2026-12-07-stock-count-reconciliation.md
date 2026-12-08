# Inventory reconciliation: stock counts

## Workflow and decisions

ADMIN or MANAGER opens Inventory → a batch → Record physical count. Enter the quantity
actually counted and a required reason, review recorded/count/difference, then confirm.
CLERK cannot write counts or read manager stock-count history.

Example: 60 recorded, 50 counted → -10 adjustment, leaving 50. Counts also support
increases and zero. A zero-difference count records a confirmed physical check.
Counts are whole quantities from 0 through 1,000,000. Known actual disposal should be
recorded through Waste instead; count differences are not represented as waste or sales.

The original receipt and received quantity remain immutable. An increase may exceed
original received quantity; it inherits the batch's existing cost, dates, product and
status. This feature corrects physical balance, not purchase invoices or historical cost.
Expired/blocked/inactive-product stock can be counted but does not become eligible for sale.

## API

- POST `/api/v1/batches/{batchId}/stock-counts` requires session, CSRF and Idempotency-Key.
  JSON: `{"countedQuantity":50,"reason":"Shelf count found 10 fewer packets","version":7}`.
  Returns 201 ApiResponse with id, batchId, previousQuantity, countedQuantity, delta,
  reason, actorLabel, createdAt and batchVersion. Exact retries replay 201 with
  Idempotency-Replayed: true. The response describes the saved count, not a fresh stock balance.
- GET the same path accepts page and size (1–100), returning newest-first count history.
- Unknown/other-store batch: 404. Stale batch version: 409 VERSION_CONFLICT.
- Reusing a key for changed count, reason, version or batch: 409 IDEMPOTENCY_CONFLICT.
- Invalid or missing count/reason/version/key: 400. Clerk: 403. Missing session: 401.

## Consistency

One transaction locks actor → product → store, matching receiving/sales/waste lock order.
It loads batch state after acquiring the product lock, checks its version, writes count,
signed ADJUSTMENT movement, audit entry and idempotency response together. The original
received quantity stays unchanged. Movements link to the count with a same-store/batch FK.
A count which changes quantity increments inventory revision so existing analysis becomes
stale. A confirmed unchanged count has zero delta and does not stale a forecast.

If a sale or another write changes the batch during counting, reload and physically count
again. If a submission outcome is uncertain, the UI freezes the payload/key and offers
Retry same count. It blocks drawer closure and warns on page reload until resolved.
Do not force reload an unresolved submission: pending retries are kept in memory.
After confirmed success, the UI reloads the live balance rather than assuming it still
equals the saved count when a replay happens after subsequent sales.

## Rollout and verification

Restart with the normal PostgreSQL configuration to apply V014__stock_count_reconciliation.sql.
It relaxes the original receipt cap while preserving a bounded nonnegative balance, adds
stock_count history and extends movement source constraints for signed/zero adjustments.

Service tests cover shortages, excess stock, empty/no-change counts, stale versions,
same-key replay, key conflict including another batch and other-store rejection.
Controller tests cover ADMIN/MANAGER/CLERK, CSRF and strict numeric/required-field validation.
Frontend API tests cover unchanged retry keys/payload and version-conflict handling.

StockCountPostgresIntegrationTest is opt-in through FRESHLOOP_DB_URL and runs only when
the PostgreSQL database name ends in `_test`. It uses uniquely identified synthetic data
and leaves those test records for inspection. It checks migration/schema validation,
receipt preservation, signed ledger sum, unchanged-count revision, retry and real DB rollback.
Run with the dedicated test DB selected:

```powershell
.\mvnw.cmd '-Dtest=StockCountPostgresIntegrationTest' test
```

This session has no configured PostgreSQL connection, so that test is skipped; database
execution, concurrency and interactive browser behaviour are not claimed as verified.
