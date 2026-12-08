# Supplier Returns Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Let authorized staff record physical stock sent back to a supplier from a batch, with immutable audit, ledger, retry, and UI history.

**Architecture:** Add a `supplier_return` record linked to the existing batch/receipt/supplier and optional purchase order. A transactional service decreases `inventory_batch.available_quantity`, writes a negative `SUPPLIER_RETURN` movement, audit event, inventory revision, and idempotency response together. Extend batch detail with a return form and paginated return history.

**Tech Stack:** Spring Boot 4.2, Spring Data JPA, Flyway, PostgreSQL, JUnit/Mockito, React, Node test runner, Vite.

**Spec:** `Freshloopfood_BE/docs/superpowers/specs/2026-12-07-supplier-returns-design.md`

## Global Constraints

- Original receipts and purchase-order delivery records remain immutable.
- Return quantities are whole positive integers and cannot exceed current physical stock.
- Return writes require session authentication, CSRF, Idempotency-Key, and ADMIN or MANAGER authority.
- Exact retries replay the original response; changed payloads with the same key return `IDEMPOTENCY_CONFLICT`.
- Existing actor → product → store lock order and inventory revision behavior remain intact.

## Review Focus

- Returning all available stock must succeed and leave zero physical stock; insufficient stock must not partially write.
- A return after a sale, waste, or stock count must use the latest batch version and reject stale screens.
- Cross-store/unknown batches must not leak whether a return or batch exists.
- Database movement constraints must allow only a negative return linked to exactly one return record.
- An uncertain frontend response must retry the identical quantity, reason, version, and key rather than creating a second return.

### Task 1: Backend persistence and transaction

**Files:**
- Create: `Freshloopfood_BE/src/main/resources/db/migration/V017__supplier_returns.sql`
- Create: `Freshloopfood_BE/src/main/java/com/freshloop/inventory/entity/SupplierReturn.java`
- Create: `Freshloopfood_BE/src/main/java/com/freshloop/inventory/repository/SupplierReturnRepository.java`
- Create: `Freshloopfood_BE/src/main/java/com/freshloop/inventory/request/CreateSupplierReturnRequest.java`
- Create: `Freshloopfood_BE/src/main/java/com/freshloop/inventory/response/SupplierReturnResponse.java`
- Create: `Freshloopfood_BE/src/main/java/com/freshloop/inventory/service/SupplierReturnService.java`
- Modify: `StockMovement.java`, `StockMovementRepository.java`, `MovementPageResponse.java`
- Test: `Freshloopfood_BE/src/test/java/com/freshloop/inventory/service/SupplierReturnServiceTest.java`

**Interfaces:**
- `CreateSupplierReturnRequest(long quantity, String reason, long version)`.
- `SupplierReturnService.returnStock(UUID batchId, String key, CreateSupplierReturnRequest request)` returns `Result(SupplierReturnResponse returnRecord, boolean replayed)`.
- `SupplierReturnService.history(UUID batchId, int page, int size)` returns a page containing `SupplierReturnResponse` items and standard page metadata.
- `StockMovement` gains `supplierReturnId`; `MovementPageResponse` exposes that source ID and maps `SUPPLIER_RETURN` as a normal signed movement.

- [ ] Write service tests for full/partial return, validation, stale version, insufficient stock rollback, exact replay, key conflict, and audit/movement linkage.
- [ ] Run the focused service test and confirm the new service/schema types are missing or behavior fails.
- [ ] Add V017 with `supplier_return`, same-store foreign keys to batch/receipt/supplier/optional purchase order/actor, bounded quantity and reason checks, history index, `supplier_return_id` on movement, and a replacement signed-source constraint permitting only negative `SUPPLIER_RETURN` rows linked to one return.
- [ ] Implement the entity, repository, request validation, response, and service using the stock-count idempotency/hash/audit patterns; lock actor, product, store, reload batch, check version and balance, save all records, increment inventory revision, and serialize the replay response.
- [ ] Run `.mvnw.cmd -Dtest=SupplierReturnServiceTest test` and confirm all focused service tests pass.

### Task 2: Backend HTTP security contract

**Files:**
- Create: `Freshloopfood_BE/src/main/java/com/freshloop/inventory/controller/SupplierReturnController.java`
- Create: `Freshloopfood_BE/src/test/java/com/freshloop/inventory/controller/SupplierReturnControllerSecurityTest.java`

**Interfaces:**
- `POST /api/v1/batches/{batchId}/supplier-returns` accepts `Idempotency-Key`, returns 201 and `Idempotency-Replayed: true` on replay.
- `GET /api/v1/batches/{batchId}/supplier-returns?page=&size=` returns newest-first history.

- [ ] Add WebMvc tests for anonymous, CLERK, ADMIN, and MANAGER access, CSRF, strict numeric/request validation, pagination bounds, and replay header/status.
- [ ] Implement the controller using the existing `StockCountController` response conventions and security configuration.
- [ ] Run `.mvnw.cmd -Dtest=SupplierReturnControllerSecurityTest test` and confirm the HTTP contract passes.

### Task 3: Batch-detail return UI

**Files:**
- Modify: `Freshloopfood_FE/src/features/inventory/inventoryApi.js`
- Create: `Freshloopfood_FE/src/features/inventory/SupplierReturnForm.jsx`
- Create: `Freshloopfood_FE/src/features/inventory/SupplierReturnHistory.jsx`
- Modify: `Freshloopfood_FE/src/features/inventory/BatchDetail.jsx`
- Modify: `Freshloopfood_FE/src/styles.css`
- Test: `Freshloopfood_FE/src/features/inventory/inventoryApi.test.js`

**Interfaces:**
- `recordSupplierReturn(batchId, body, key)` posts to `batches/{batchId}/supplier-returns`.
- `listSupplierReturns(batchId, filters, signal)` reads the paginated history.

- [ ] Add frontend API tests proving CSRF, same-origin credentials, idempotency header, frozen retry body/key, and preserved 409 version/insufficient-stock errors.
- [ ] Implement the return form with quantity maxed at the current physical balance, required reason, version capture, confirmation copy, pending navigation guard, and same-payload retry after uncertain outcomes.
- [ ] Implement newest-first return history showing quantity, supplier, reason, cost basis, actor label, and timestamp without exposing UUIDs.
- [ ] Mount the form and history in `BatchDetail` for `canManage` users, refresh the batch/movement history after success, and add the `SUPPLIER_RETURN` movement label.
- [ ] Run `node --test src/features/inventory/inventoryApi.test.js` and `npm run build` from `Freshloopfood_FE`.

### Task 4: Integrated verification and documentation

**Files:**
- Modify: `Freshloopfood_BE/README.md`, `Freshloopfood_FE/README.md`
- Test/verify: existing backend suite and frontend test/build commands

- [ ] Document the endpoint, permissions, migration V017 requirement, and physical-stock semantics.
- [ ] Run `.\mvnw.cmd test` from `Freshloopfood_BE` and record any pre-existing failures separately from return failures.
- [ ] Run the complete frontend test command used by the repository and the production build.
- [ ] If PostgreSQL is configured, run the focused migration/integration coverage against a database whose name ends in `_test`; otherwise report that database execution remains unverified.
- [ ] Review the final diff for accidental edits to existing user changes; do not commit without explicit user instruction.
