# Module 2: Supplier-return reporting and export

## Goal

Give managers a complete view of physical stock sent back to suppliers, including quantities, reasons, costs, actors, and dates.

## Scope

- Supplier-return history across batches.
- Filters for supplier, product, reason, and date range.
- Summary totals for returned quantity and value.
- CSV export using the same safe escaping and confirmation pattern as purchase-order export.
- Links from each return to its batch and original purchase-order delivery.

## Implementation steps

1. Inspect existing supplier-return list and response contracts.
2. Add a store-scoped paginated reporting endpoint with validated filters.
3. Add aggregate totals that respect the same filters.
4. Add the frontend report page and navigation entry.
5. Add filter controls, summary cards, empty states, and batch links.
6. Reuse the CSV helper with an export preview and all-page loading.
7. Add backend service/controller tests and frontend API/export tests.
8. Verify that returns reduce physical stock but do not rewrite original receipt history.

## Acceptance criteria

- A manager can find every return by supplier, product, date, or reason.
- Totals match the filtered rows and preserve monetary precision.
- CSV output matches the on-screen filtered dataset.
- Unauthorized users cannot access the report.
