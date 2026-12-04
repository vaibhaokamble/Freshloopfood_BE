# Waste recording implementation

Continue the approved feature-by-feature modular monolith workflow. Record actual disposal from a single batch, preserve its cost and product facts, reconcile physical stock and signed movements, and connect React confirmation, history and detail. UUIDs remain internal to the UI. Local security remains deferred. The owner authorized documentation updates and local commits of both repositories after verification; no push is requested.

## Decisions and boundaries

Reuse the existing actor -> product -> store lock order and operation-scoped idempotency. Use a batch projection before waiting for the product lock, then load current mutable stock. Disposal can remove expired/blocked/inactive-product stock. EXPIRED describes a reached expiry date; OTHER requires a note. Quantity is a whole count 1..1,000,000 and cannot exceed physical balance. Server captures batch cost (including zero), product name/SKU/unit and batch code. Total cost must fit NUMERIC(14,2). No payments, returns, waste edit/delete, forecasting or authentication in this increment.

Assume the existing single-store local-development scale. Derived repositories, bounded history pages and one-product transactions preserve current performance and maintenance expectations. No external services or dependencies are needed. Atomic rollback and replay protect reliability; development APIs retain the explicitly deferred security boundary.

## Implementation and verification

- [x] Add V007, Waste entity/request/response/repository/service/controller and negative WASTE movement source.
- [x] Verify snapshots, eligibility, bounds, retries, concurrent stock writers, rollback, scoped date history and restart against PostgreSQL.
- [x] Build Waste entry, confirmation, recovery, history/detail and inventory ledger UI with the current palette.
- [x] Run full backend suite, production frontend build and connected browser/responsive checks; review and fix findings.
- [x] Update approved API/data/UX/progress evidence, remove temporary QA scripts, stop isolated services and commit both repositories locally.
