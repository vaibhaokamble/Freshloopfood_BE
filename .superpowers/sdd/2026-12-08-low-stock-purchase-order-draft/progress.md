# SDD ledger — plan: docs/superpowers/plans/2026-12-08-low-stock-purchase-order-draft.md

Pre-flight: Task 1 produces the navigation state and batch-resolution contract consumed by Task 2's purchase-order form; the existing API already supplies the required batch product ID.

Ruling: preserve the shared uncommitted workspace and do not commit — the user has requested explicit commit instructions, and this feature must not commit unrelated existing work.

Ruling: replace the planned `getBatch` API test with a pure draft-quantity helper test — `getBatch` already exists and is covered by the current inventory API pattern, while the new quantity rule is the behavior introduced by this feature.

Task 1: complete — `node --test src/features/purchasing/purchaseOrderDraft.test.js` → 1/1 passed after RED module-not-found failure.

Task 2: complete — navigation context, batch resolution, active-product fallback, quantity prefill, product lock, dismissal, and post-create clearing implemented; full `npm test` → 20/20 passed.

Task 3: complete — `npm test; npm run build; git diff --check` → 20/20 tests passed, Vite build exit 0, diff check exit 0.

Final review: self-review — the independent reviewer did not return within the available wait window; reviewed the changed navigation, draft resolution, fallback, locking, and clearing flow locally after the green suite.
