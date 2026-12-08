# Low-stock purchase-order draft Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Open the purchase-order form from a low-stock alert with the alert's product locked and its current reorder point suggested as the quantity.

**Architecture:** Pass an in-memory navigation context containing the alert batch ID. The purchase-order page resolves the batch through the existing inventory API, matches its product against the already-loaded catalog, and initializes the existing form without changing the purchase-order backend contract.

**Tech Stack:** React 19, Vite, existing Fetch API helpers, Node's built-in test runner.

**Spec:** `docs/superpowers/specs/2026-12-08-low-stock-purchase-order-draft-design.md`

## Global Constraints

- Do not automatically create or submit a purchase order.
- Do not add a database migration or new dependency.
- Preserve the existing idempotent purchase-order submission flow.
- If the batch or product is unavailable/inactive, fall back to normal product selection.

## Review Focus

- Alert navigation must not lose the draft while the purchase-order catalog is loading.
- A product with reorder point `0` must suggest quantity `1`, not `0`.
- A missing or inactive product must not leave an invalid locked selection.
- Normal navigation to Purchase Orders must retain the empty form.
- Successful creation must clear the draft so a later refresh does not duplicate the context.

### Task 1: Navigation context and batch resolution

**Files:**
- Modify: `Freshloopfood_FE/src/app/App.jsx`
- Modify: `Freshloopfood_FE/src/features/risk/AlertDetail.jsx`
- Modify: `Freshloopfood_FE/src/features/risk/RiskPage.jsx`
- Modify: `Freshloopfood_FE/src/features/risk/AlertQueue.jsx`
- Modify: `Freshloopfood_FE/src/features/inventory/inventoryApi.js`
- Create: `Freshloopfood_FE/src/features/purchasing/purchaseOrderDraft.js`
- Test: `Freshloopfood_FE/src/features/purchasing/purchaseOrderDraft.test.js`

**Interfaces:**
- `navigate(section, state?)` accepts an optional in-memory state object.
- `PurchaseOrdersPage` receives `draft` and `onDraftConsumed` callbacks.
- `getBatch(batchId, signal)` remains the source of the current product ID.

- [ ] Add a failing pure-helper test proving a reorder point of `0` suggests quantity `1` and a positive reorder point is preserved.
- [ ] Run the focused test and confirm it fails before the helper exists.
- [ ] Pass `{ batchId: alert.batchId }` from the low-stock alert action and route it to Purchase Orders.
- [ ] Resolve the batch on Purchase Orders load and expose the matching active catalog product to the form.
- [ ] Run the focused test and confirm it passes.

### Task 2: Prefilled purchase-order form

**Files:**
- Modify: `Freshloopfood_FE/src/features/purchasing/PurchaseOrdersPage.jsx`
- Test: `Freshloopfood_FE/src/features/inventory/inventoryApi.test.js`

**Interfaces:**
- `PurchaseOrderForm` accepts optional `initialProductId`, `initialQuantity`, and `onDraftConsumed` props.

- [ ] Add a failing test for the quantity rule: `max(1, product.reorderPoint)`.
- [ ] Initialize the existing form once after catalog and batch data are available; lock only the product selector for a valid active product.
- [ ] Keep supplier selection editable and keep quantity editable.
- [ ] Clear the draft after successful creation and when the user chooses the normal form path.
- [ ] Run `npm test`.

### Task 3: Production verification

**Files:**
- No additional files.

- [ ] Run `npm test` and confirm all tests pass.
- [ ] Run `npm run build` and confirm Vite exits with code 0.
- [ ] Run `git diff --check` in both repositories.
