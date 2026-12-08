# Product reorder defaults

## Intent

Make low-stock purchase-order drafts operationally useful by storing the
preferred supplier and default order quantity on each product.

## Goals

- Let admins choose an optional preferred active supplier for a product.
- Let admins set a default order quantity from 1 through 1,000,000.
- Validate supplier ownership and activity on create and update.
- Use the preferred active supplier and default quantity when creating a
  low-stock draft; otherwise leave the manager's choices manual.
- Keep existing products and API clients compatible with defaults.

## Non-goals

- Supplier-specific pricing, lead times, or multiple supplier rankings.
- Automatic purchase-order submission.
- Changing purchase-order persistence or stock movement behavior.

## Approach

Flyway V019 adds nullable `product.preferred_supplier_id` with `ON DELETE SET
NULL`, plus `product.default_order_quantity` defaulting to `1`. Product create
and update requests carry the optional supplier ID and quantity; the service
checks that the supplier belongs to the current store and is active. The
frontend loads active suppliers into the product form. Low-stock draft
resolution selects the preferred supplier only when it is still active and
falls back to manual supplier selection otherwise.
