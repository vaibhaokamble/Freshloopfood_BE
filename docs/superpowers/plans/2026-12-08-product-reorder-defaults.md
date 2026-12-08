# Product reorder defaults Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Store preferred suppliers and default order quantities on products and use them in low-stock purchase-order drafts.

**Architecture:** Extend the existing product model/API with backward-compatible defaults and same-store active-supplier validation. The frontend product form edits the settings, while the existing draft resolver consumes current product and supplier catalogs without changing the purchase-order API.

**Tech Stack:** Spring Boot, PostgreSQL/Flyway, React 19, Vite, Node test runner.

**Spec:** `docs/superpowers/specs/2026-12-08-product-reorder-defaults-design.md`

## Global Constraints

- Preferred supplier is optional; default order quantity defaults to `1`.
- Supplier must belong to the current store and be active when assigned.
- Deleting a supplier clears the product preference through `ON DELETE SET NULL`.
- Low-stock drafts never submit automatically and fall back to manual choices when the preference is unavailable.
- Do not create a commit; preserve existing uncommitted work.

## Review Focus

- Missing legacy fields must default safely for existing product clients.
- A supplier from another store or an inactive supplier must be rejected.
- Clearing a preferred supplier on update must persist as null.
- A deactivated preferred supplier must not be selected in a draft.
- A default quantity of `1` must remain valid and editable in the purchase-order form.

### Task 1: Product persistence and validation

**Files:**
- Create: `Freshloopfood_BE/src/main/resources/db/migration/V019__product_reorder_defaults.sql`
- Modify: product entity, requests, response, service, supplier repository
- Test: product request/service tests

- [ ] Write failing tests for default quantity and supplier validation.
- [ ] Run focused backend tests and observe expected failure.
- [ ] Add V019, fields, compatible constructors, same-store active validation, and update clearing.
- [ ] Run focused backend tests and confirm pass.

### Task 2: Product settings UI

**Files:**
- Modify: `Freshloopfood_FE/src/features/products/ProductForm.jsx`
- Modify: product API/catalog wiring as needed
- Test: frontend product settings helper/behavior test

- [ ] Write a failing test for the product payload carrying supplier ID and default quantity.
- [ ] Load active suppliers and add optional supplier plus quantity fields to create/edit.
- [ ] Preserve the current product form retry and version-conflict behavior.
- [ ] Run frontend tests and confirm pass.

### Task 3: Low-stock draft integration

**Files:**
- Modify: `Freshloopfood_FE/src/features/purchasing/purchaseOrderDraft.js`
- Modify: `Freshloopfood_FE/src/features/purchasing/PurchaseOrdersPage.jsx`
- Test: `Freshloopfood_FE/src/features/purchasing/purchaseOrderDraft.test.js`

- [ ] Write failing tests for preferred active supplier selection and inactive-supplier fallback.
- [ ] Use default order quantity with a safe fallback for legacy product payloads.
- [ ] Prefill supplier while keeping product locked and all choices editable as specified.
- [ ] Run full frontend tests.

### Task 4: Final verification

- [ ] Run focused backend tests.
- [ ] Run full frontend tests and production build.
- [ ] Run `git diff --check` in both repositories.
