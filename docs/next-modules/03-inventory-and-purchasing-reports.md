# Module 3: Inventory and purchasing reports

## Goal

Turn operational records into decision-ready reports for stock movement, order fulfillment, receiving cost, waste, and reconciliation.

## Scope

- Inventory movement report: receipts, sales, waste, counts, and supplier returns.
- Purchase-order fulfillment report: ordered, received, cancelled, remaining, and cycle time.
- Product and supplier grouping.
- Date range, status, and product/supplier filters.
- CSV export and summary totals.

## Implementation steps

1. Define report row contracts and a consistent business-date/timezone policy.
2. Add backend query services with store isolation and bounded date ranges.
3. Add aggregate queries separately from paginated detail queries.
4. Add report endpoints with validated filters and stable sorting.
5. Build frontend report tabs with loading, error, empty, and permission states.
6. Add export previews and all-page exports.
7. Add tests for date boundaries, cancelled orders, partial deliveries, and decimal cost precision.
8. Compare report totals against inventory, purchasing, sales, waste, and return records.

## Acceptance criteria

- Report totals reconcile to source transactions.
- Date ranges use the store timezone consistently.
- Large quantities and INR values retain precision.
- Reports remain performant with pagination and bounded queries.
