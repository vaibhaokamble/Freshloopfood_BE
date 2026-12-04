# Catalog maintenance implementation plan

Goal: complete product/supplier REST operations and their React controls while preserving receiving history.

Architecture: extend the existing modular monolith's catalog and supplier controllers, request records, services and derived repositories. Reuse ApiResponse, validation, version conflicts, drawers and the copper/ivory design. No new dependencies, schema changes, security implementation or automatic commits.

The owner requested implementation and approved catalog documentation updates. Existing FRD REQ-02 keeps SKU immutable and locks unit after the first receipt. This increment permits deleting unused catalog entries; referenced entries return a conflict and offer deactivation. Keeping all entries forever was considered, but does not provide the requested delete operation. Cascading history deletion would violate traceability.

- [x] Add PostgreSQL-backed failing HTTP tests for product partial updates, supplier detail, unused deletion, version checks, invalid/unknown fields, store separation and history protection.
- [x] Add UpdateProductRequest and PATCH /products/{productId}. Preserve omitted fields, require version, reject explicit null for mandatory fields, normalize money/text and lock the product before checking receipt-derived unit protection. Increment inventory revision on actual changes.
- [x] Add GET /suppliers/{supplierId} and Location on supplier creation. Add DELETE /products/{productId}?version=N and DELETE /suppliers/{supplierId}?version=N. Lock and check version before deletion. Foreign keys prevent deleting referenced rows; map that case to PRODUCT_IN_USE/SUPPLIER_IN_USE.
- [x] Connect product edit/active controls, supplier detail, and deliberate delete confirmation in React. Preserve values after validation, require review after version conflicts, and refresh list/counts after success. Explain deactivation when deletion is blocked.
- [x] Run full backend tests against disposable PostgreSQL, production frontend build, and browser CRUD/history-protection checks. Record actual evidence in README/API/progress. Remove temporary QA scripts. Leave changes uncommitted.

Review focus: concurrent receipt versus unit change/deletion; stale UI versions; mandatory fields supplied as null; no-op updates; deleting historical references. The existing product lock, version comparison, database foreign keys and regression tests cover these cases. Authentication remains deferred and requests use the oldest development store. This local learning project has no new scale or availability targets in this increment.
