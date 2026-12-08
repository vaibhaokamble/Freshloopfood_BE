# Supplier returns design

## Intent

Let authorized store staff record stock physically sent back to its supplier.
The return reduces the batch's current physical balance while preserving the
original receipt, cost, supplier, and purchase-order history.

## Scope

- Add an immutable supplier-return record linked to the store, batch, receipt,
  supplier, actor, quantity, cost basis, reason, and optional purchase order.
- Add a signed `SUPPLIER_RETURN` stock movement with a negative delta.
- Validate whole positive quantities, required bounded reasons, current batch
  version, and available physical stock inside one transaction.
- Protect the write with the existing session, CSRF, role, idempotency, locking,
  audit, and retry conventions.
- Add a return action and history to the existing batch-detail inventory UI.
- Keep the original receipt and purchase-order delivery records immutable.

## Non-goals

No supplier credit notes, accounting settlement, shipment tracking, return
editing/deletion, automatic purchase-order cancellation, or new supplier CRUD.

## Approaches

Batch-level returns were selected over purchase-order-only returns because the
physical stock balance is owned by the batch and a valid return may occur even
when the original order is unavailable. The optional purchase-order link keeps
procurement traceability when it exists. Reusing waste was rejected because a
supplier return is not disposal and must remain distinguishable in audit and
cost reporting.

## API and consistency

Add `POST /api/v1/batches/{batchId}/supplier-returns` and a paginated
`GET` history on the same resource. The request contains quantity, reason, and
the current batch version. The response identifies the saved return and delta;
exact retries replay the original response. Unknown or cross-store batches are
404, stale versions are 409, insufficient stock is 409, and invalid input is
400. ADMIN and MANAGER may write/read return history; CLERK may not write or
read manager-only history, matching stock-count controls.

The service acquires locks in the existing actor → product → store order,
reloads the batch, checks version and balance, then saves the return, negative
movement, audit event, inventory revision, and idempotency response together.

## Verification

Add focused service/controller tests for validation, permissions, CSRF,
cross-store access, stale versions, insufficient stock, exact retry/conflict,
ledger linkage, and rollback. Add frontend API tests for CSRF and frozen retry
payloads, then run the focused backend tests, frontend tests, and production
build.
