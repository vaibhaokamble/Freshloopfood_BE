# Test strategy and requirement traceability

## Daily analysis and dashboard verification — 5 December 2026

The backend `mvnw.cmd -o -ntp -B clean verify` passed 88 tests against disposable PostgreSQL with fresh V001–V010 migrations. New integration cases verify the store-local 06:00 scheduled trigger, one successful run per business date, and dashboard separation of current operations from unavailable forecast exposure. The frontend production build and three risk formatter tests passed after the dashboard layout revision. Isolated HTTP QA confirmed one near-expiry/saleable batch, one alert, ₹60.00 sales, ₹22.00 waste cost and null exposure. Browser checks confirmed the matching display, alert/inventory navigation, a prior-day waste filter returning ₹0.00 and reset to ₹22.00. Document width did not exceed viewport width at 360, 768 or 1280 pixels.

## Test approach and evidence

Test business arithmetic as unit tests, database integrity and locks against real PostgreSQL, HTTP behavior through Spring integration tests, and critical React interactions through component tests. Automate one browser journey from receipt through sale to review and waste. A test is complete only when its actual execution result is saved. All cases below are planned until implemented and run.

Use a fixed store clock, deterministic seed fixtures, and isolated test data. Prefer Testcontainers when Docker is available. Otherwise use a dedicated disposable PostgreSQL database with an explicit test-only connection and cleanup process. Never point automated cleanup at a personal or production database. An in-memory substitute cannot establish PostgreSQL locking correctness.

## Requirement coverage matrix

| Requirement | Acceptance | Main cases | Release evidence |
| --- | --- | --- | --- |
| REQ-01 identity | AC-01 | T01-T04 | API authorization results |
| REQ-02 catalog | AC-02 | T05-T07 | Catalog and duplicate check |
| REQ-03 receipt | AC-03 | T08-T11 | Receipt and one ledger entry |
| REQ-04 ledger | AC-04 | T12-T14 | Zero reconciliation differences |
| REQ-05 sales | AC-05, AC-06 | T15-T21 | Split allocation and race test |
| REQ-06 risk | AC-07 | T22-T29 | Calculation assertions |
| REQ-07 review/waste | AC-08 | T30-T35 | Episode and disposal results |
| REQ-08 dashboard | AC-09 | T36-T39 | Card-to-query comparison |
| REQ-09 verification | AC-01 through AC-10 | T01-T46 | Actual reports and failures fixed |
| REQ-10 delivery | AC-10 | T40-T46 | Clean setup, demo, CI evidence |

## Identity and catalog cases

Catalog maintenance coverage in `CatalogMaintenanceIntegrationTest` passed six methods on 4 December 2026. It checks product partial updates, normalization, omitted/null/unknown fields, price validation, stale and unchanged versions, supplier detail/Location, unused deletion, mandatory deletion versions, history protection, unit locking, deactivation, store isolation, simultaneous edits and deletion racing receipts. Together with existing catalog, migration, supplier and receiving tests, the full suite passed 19 tests. Browser evidence covers catalog editing, delete confirmation/success, blocked deletion with deactivation and preserved stock. Permission tests remain deferred with security.

- T01 login with valid account returns role/store and a working session. Wrong password produces a generic 401 and no session. Logout prevents further protected calls.
- T02 a CLERK directly posts a receipt and waste request. Both return 403 and create zero rows.
- T03 missing or invalid CSRF token fails a write with 403. Correct token succeeds. Login session rotation and token refresh work.
- T04 an unknown or other-store product ID gives 404 without disclosing another store's record. Use an isolated second-store fixture solely for negative testing.
- T05 duplicate SKU with case/whitespace variation gives 409 and one catalog item remains.
- T06 negative price, overly long name, malformed email, and unknown fields return field errors. A valid catalog update increments version.
- T07 deactivated product blocks receiving and sales; existing history remains readable. Unit update after first receipt is rejected.

## Receiving and ledger cases

`InventoryControllerIntegrationTest` adds eight passing methods for status control: block/unblock with unchanged quantities/one receipt movement, audit reasons, version conflict and no-op behavior, invalid requests, status/product/empty filters, expired unblock, concurrent reviews, audit-failure rollback and cross-store read/write/history rejection. These cover the status-control portion of T13 and extend T14 rollback coverage. The full backend suite passed 27 tests. Sale/waste arithmetic in T12 remains planned.

Inventory browser checks passed for reason entry/confirmation, saved audit history, two-tab stale status conflict, reload after a deliberately lost committed response, product/status/empty filter controls, empty results, expired stock remaining ineligible and responsive widths 360/768/1280. The reason-field helper spacing was corrected and rechecked. These are manual UI checks, not an automated React test suite or the future full sale/waste journey.

Implemented receiving coverage lives in `ReceivingControllerIntegrationTest`. All eight receiving tests passed against PostgreSQL on 4 December 2026 in the 13-test backend suite. They cover T08-T11, the receipt rollback portion of T14, ledger reconciliation after two deliveries and restart, inactive catalog records, malformed fields, store-local dates, cross-store rejection and concurrent requests. A real TCP HTTP case checks 201 Created, Location and identical replay responses/headers. The complete sale/waste reconciliation in T12 and blocking in T13 remain planned.

Manual browser evidence covers delivery review/save, a response deliberately dropped after commit, same-key recovery with one movement, duplicate-batch validation retaining values, batch detail/history, page reload and 360/768/1280 responsive layouts. This is receiving-specific evidence, not the full receipt/sale/waste browser journey or automated React component coverage.

- T08 receive quantity 40 with valid future expiry. Receipt, batch, +40 movement, audit, and revision increment all commit.
- T09 zero/fractional quantity, future receipt date, expiry equal to today, expiry before receipt, and missing supplier each fail without writes.
- T10 send identical receipt/key sequentially and concurrently. Both callers get the same resource and exactly one receipt/movement exists. Same key with changed quantity returns 409.
- T11 submit a reused product/batch code with a new key. Return 409 and preserve balances.
- T12 after a receipt of 40, sale of 10, and waste of 2, balance and ledger sum both equal 28.
- T13 block stock and verify physical quantity unchanged, saleable quantity reduced, audit reason retained. Unblock only restores date-eligible stock.
- T14 inject failure after balance update but before movement completion. Transaction rollback restores all quantities and event counts.

## Sales and concurrency cases

Executed on 4 December 2026: all 13 SaleControllerIntegrationTest methods passed in the 40-test backend suite. They verify FEFO splits and stable ties, eligible stock and store-midnight boundaries, immutable price/product snapshots after restart, no partial deduction on shortage, concurrent keys/replays, rollback on movement/audit failure, validation/overflow, scoped history and cross-store rejection. Unsupported extreme calendar years return 400 before date arithmetic. Browser checks verified split confirmation, two-tab shortage/correction, same-key recovery after a deliberately lost committed response, zero-stock feedback, product/empty history, saved detail without UUIDs, inventory signed ledger, reload persistence and responsive layouts. Five completed QA sales reconciled allocations and batch movement sums. See the verification record for exact evidence and limits. Automated React tests, load testing and the complete waste journey remain pending.

- T15 sell 50 from A=40 and B=35, A earlier. Result is allocations 40 and 10, balances 0 and 25, total 1500.00 at 30.00.
- T16 with 25 available, request 26. Return 409 and preserve sale count, allocation count, ledger, revision, and balance.
- T17 earliest batch is blocked, expiry-date, or already empty. It receives no allocation. Tie on expiry sorts by receipt date, then ID.
- T18 synchronize two independent transactions selling four from five units. Release both through a barrier. Exactly one commits, the other returns stock conflict, final balance one, and one sale/movement source exists.
- T19 force a network retry and concurrent same-key sale. Both responses reference one sale and quantities change once. Changed payload/key conflict is rejected.
- T20 race sale against waste and sale against batch blocking, using the common product lock. Final state follows a valid serial order and never oversells or bypasses a committed block.
- T21 force a bounded lock timeout. Return INVENTORY_BUSY. Retry with original key succeeds after release. Verify no stranded committed idempotency reservation.

## Forecast and date cases

Implemented/verified on 5 December 2026: 17 calculator cases, two coordinator timeout cases and ten analysis integration cases passed in the earlier 83-test suite. Connected browser checks covered generation/detail, explicit no-history/zero-sales/blocked states, failed generation preserving the previous result, stale price refresh, product/band/empty filters, saved results after reload, hidden UUIDs and 360/768/1280 layouts. Final assertions confirmed calculated values and unchanged reconciled stock. Three frontend formatter tests and production build passed. V009 adds three alert integration cases; the full suite now passes 86 tests. Scheduling/dashboard remain later work.

- T22 Q=100, d=5, D=12, price=30. Assert expected 60, surplus 40, risk 40%, exposure 1200.00.
- T23 batches 40 at d=2 and 60 at d=5, D=12. Assert expected 24 and 36, surplus 16 and 24, total exposure 1200.00 at price 30. Demand allocation is counted once.
- T24 no completed observation days gives null demand, null surplus, INSUFFICIENT_HISTORY, and no fabricated zero estimate.
- T25 three observed days with one zero-sale day includes all three days in the denominator and yields LOW confidence. Seven completed zero-sale days yield D=0 and ZERO_RECENT_SALES explanation.
- T26 percentages exactly 0,20,50,80 and just above each boundary map to specified bands. Decimal calculations round only at the display boundary.
- T27 run at store-local 23:59 and 00:01 using an injected clock. The lookback excludes the current day and expiry eligibility changes at midnight, independently of scheduler execution.
- T28 blocked and date-ineligible batches stay in physical inventory, produce their review types, and are excluded from expected sale allocations and exposure totals.
- T29 change stock or selling price after analysis and verify STALE. Run analysis again and verify fresh revision. Fail mid-run and verify readers still see the previous complete generation.

## Alert and waste cases

V009 alert review was verified on 5 December 2026. T30 repeated runs retained one active episode; a cleared condition followed by recurrence opened episode 2. T31 acknowledgment and note-based resolution recorded immutable history without changing stock/revision, and identical resolution retry returned the current result. T32 successful generation automatically closed a cleared condition; stale versions and invalid transitions returned 409. A forced analysis audit failure rolled back new alert/review rows with the generation. All four types were exercised. Connected UI checks covered review and history, filtering, hidden UUIDs, and 360/768/1280 layouts. The final 86-test backend suite, three frontend formatter tests, and production build passed.

Waste verification on 4 December 2026: 14 integration methods passed in the 54-test backend suite. Actual API writes cover cost snapshots, negative ledger reconciliation, retries, concurrency with sales, rollback, validation, zero cost/overflow, history and store isolation. Connected browser checks passed for required OTHER notes, explicit disposal review, expired/blocked/inactive stock, lost-response recovery with navigation guard, detail/ledger links, history filters, actor labels, no visible UUIDs, reload persistence and responsive widths 360/768/1280. Three QA waste events reconciled their costs, movement links and balances. Alert cases below remain planned. See the verification record for executed evidence and limits.

- T30 run analysis twice with unchanged conditions. One active-condition alert per batch/type remains. No duplicate open queue entries appear.
- T31 acknowledge and resolve with note. Inventory is unchanged. The same persistent condition stays in the resolved episode. After clear and recurrence a new episode opens.
- T32 automatic condition clearing resolves open review and preserves the event trail. Concurrent conflicting review updates return a version conflict.
- T33 record waste of two from five, confirm balance three and cost 44.00 at batch cost 22.00. A retry creates one waste event and one movement.
- T34 waste exceeding balance, negative quantity, or OTHER without a note fails without writes.
- T35 two analysis triggers execute with one store lock. One runs and one reports already running/skipped. Failure records sanitized status and leaves no partial snapshot generation.

## Dashboard and interface cases

- T36 today's revenue matches stored sale totals within store-local boundaries. A sale near midnight appears on the correct date.
- T37 waste value uses captured cost. Exposure uses snapshot selling price. Mixed product units have no aggregate units card.
- T38 all cards navigate to matching filtered lists. No analysis displays Analysis needed. A failed refresh retains prior data with time and stale state.
- T39 test loading, empty, error, duplicate click, validation retention, session expiry, keyboard focus, and widths 360/768/1280 on every main form.

## Release and operational cases

- T40 bootstrap from a fresh database, run migrations, seed synthetic records, log in, complete the core journey, and restart. Data survives restart.
- T41 restore a database backup into a separate instance and rerun ledger reconciliation and a sample detail lookup.
- T42 run backend tests, frontend tests, production build, and one full browser flow. Save actual exit status and report location.
- T43 scan committed files for credentials and review configuration exposure. Verify management endpoints, role protection, HTTPS cookies, and generic server errors.
- T44 apply the new release migrations to a previous-version test database with stock history. Verify preserved totals and readable historical events.
- T45 exercise the proposed load dataset and record p95 timing, failures, hardware, database size, and any missed target.
- T46 rehearse the exact three-minute demo from a reset synthetic dataset and verify backup recording and setup instructions.

## Defects and release gate

Track each defect with steps, expected/actual behavior, requirement ID, impact, evidence, and verification after repair. Critical defects include unauthorized stock changes, negative stock, lost history, duplicate deductions, or data exposure. Close these before release. Cosmetic issues may remain if documented and the core workflow is usable.

Release gate requires passing stock, permission, date, retry, forecast, and clean-start cases. Record all failed, skipped, and environment-blocked checks honestly. A green unit suite alone does not establish database concurrency safety. Use the checklist in the operations document for final evidence.
