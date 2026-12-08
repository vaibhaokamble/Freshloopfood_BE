# Module 4: Notifications and replenishment reminders

## Goal

Help managers act on low stock and operational risk without repeatedly checking the dashboard.

## Scope

- Low-stock reminder rules.
- Outstanding purchase-order awareness in reminders.
- Near-expiry and unresolved-alert reminders.
- In-app notification center first; email notifications only after delivery and opt-in rules are confirmed.
- Deduplication, acknowledgement, and notification history.

## Implementation steps

1. Define notification types, severity, recipients, cooldowns, and deduplication keys.
2. Add store-level notification preferences and migration if needed.
3. Add a scheduled evaluation service that reads current stock, alerts, and open orders.
4. Persist notifications with created, read, acknowledged, and resolved states.
5. Add secure list/read/acknowledge endpoints.
6. Add a frontend notification center and dashboard unread count.
7. Add tests for cooldowns, duplicate prevention, store isolation, and open-order suppression.
8. Add observability and a safe retry strategy for email delivery if email is enabled.

## Acceptance criteria

- Duplicate reminders are suppressed during the configured cooldown.
- Open purchase orders reduce or suppress unnecessary reorder reminders.
- Notifications are isolated by store and role.
- Users can read, acknowledge, and inspect notification history.
