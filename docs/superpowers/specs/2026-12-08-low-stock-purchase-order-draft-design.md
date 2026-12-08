# Low-stock purchase-order draft

## Intent

Let a manager move from a low-stock alert to a purchase-order form with the
known product, supplier, and suggested quantity already selected. The manager
still reviews and submits the order explicitly.

## Goals

- Preserve the current purchase-order API and idempotent submit flow.
- Carry the alert's product identity into the form and avoid a second manual
  product lookup.
- Allow the manager to choose an active supplier and edit the suggested
  quantity before submission.
- Keep the existing purchase-order page usable when opened from navigation.

## Non-goals

- Automatically creating or submitting a purchase order.
- Adding supplier preferences, lead times, or reorder templates.
- Changing stock, alert status, or backend persistence models.

## Approach

The alert detail will navigate to Purchase Orders with a small in-memory
context containing the alert's batch ID. The purchase-order page will resolve
that batch through the existing batch endpoint to obtain the product ID, then
use the already-loaded product catalog to find the product's reorder point.
The existing form will initialize once and clear the context after a
successful create or when the manager dismisses the draft. The suggested
quantity will be the product reorder point, with a minimum of one unit, and
the product will be locked to the alert's product. Supplier selection remains
required because a low-stock alert does not identify a supplier.

This is preferable to adding a backend draft endpoint because the draft is
temporary UI state and the existing create endpoint already validates the
final choices and protects retries with an idempotency key.

## Constraints and calls

- Use the existing `navigate` callback and purchase-order form; no new
  dependency or route system.
- Pass only the alert batch ID; resolve product and reorder point from current
  server-backed data rather than using stale alert fields.
- If the product is unavailable or inactive by the time the form loads, show
  the normal product selection instead of submitting invalid data.
