# FreshLoop feature delivery plan

Work through one feature at a time. The foundation checkpoint covers the running Spring Boot backend. Each following checkpoint ends with observable behavior and a walkthrough of how the code produces it. A complex feature can span several sessions.

## Workflow for each feature

1. Describe one store employee's goal using concrete inputs, expected output, and one failure case.
2. Trace the business rule, data model, and API contract. Start in the backend for persistence, transactions, permissions, or calculations. When the contract is understood, build the screen and API alongside each other.
3. Implement the smallest part that can be exercised. Keep harder rules in separately testable increments.
4. Run the relevant checks and record what actually happened. Use PostgreSQL for constraints, restart, retry, and concurrency checks. Exercise the browser when the feature includes a screen.
5. Walk through the changed files together. Explain where a request is validated, what commits, and what the user sees. Revisit unclear steps before moving to the next feature.
6. If a rule changes, compare it with the requirements, schema, API, UX, and tests. Show the proposed document edits and obtain owner confirmation before applying them. Keep commits local unless publication is requested.

## Feature sequence

| Feature | Implementation and learning sequence | Completion check |
| --- | --- | --- |
| 1. Product and supplier catalog | Connect PostgreSQL, run Flyway, save and reload one product. Then add product API validation, duplicate handling, supplier basics, search and React listing. | A saved product survives restart. Duplicate SKUs fail, and the browser shows persisted catalog records. |
| 2. Receive stock | Model a receipt, batch and movement together. Add date checks, locking, rollback and retry protection. Connect the receipt form and batch list. | Two deliveries have separate expiry dates. A repeated request leaves stock and ledger totals unchanged. |
| 3. Login and permissions | Bootstrap demo accounts, add sessions and CSRF, implement the role matrix, and connect React login/logout. | Each role logs in. A manager can receive stock and a clerk is denied by the backend. |
| 4. Inspect inventory | Show physical and eligible stock, batch ordering, block/unblock and movement history. | Blocking a batch preserves its balance and removes it from sale eligibility. |
| 5. Record sales | Implement earliest-expiry-first allocation, atomic deductions, price snapshots, retry handling, and the sale and history screens. Test concurrency and midnight eligibility. | A 50-unit sale splits 40 and 10. Two simultaneous sales of four from five produce one success. |
| 6. Record waste | Capture quantity, reason, cost and movement in one transaction. Connect the waste form and history. | A disposal reconciles with receipts, sales and remaining stock. |
| 7. Forecast and review expiry | Calculate a seven-day baseline and multi-batch surplus against worked examples. Store complete generations, handle stale data, add review transitions, connect the review screen, then exercise scheduled and manual runs. | A manager can explain the displayed inputs and record a review. Repeated runs preserve one active alert episode. |
| 8. Dashboard and release | Reconcile metrics, check accessibility and permissions, run the full browser journey, automate builds, rehearse fresh setup and restore, and prepare demo evidence. Confirm budget and organizer requirements before deployment or submission. | Another person can reproduce the demo and restored balances. Record the tested release and any known gaps. |

## Current learning checkpoint

The React catalog now connects the product and supplier screens to the backend through a Vite /api proxy. Browser checks using a disposable database verified creation, search, pagination, detail loading, duplicate handling, supplier contact clearing/deactivation and version-conflict feedback. The production build passed. The final responsive viewport pass remains unverified because browser connections timed out. The frontend README explains its structure and startup commands. The next business feature is receiving stock by batch.

The Supplier API implements creation, case-insensitive name search, pagination and version-checked partial updates. Optional contact fields can be cleared, omitted fields are preserved, and deactivation keeps the record available for history. The integration test covers saved data after restart, invalid input, stale versions and store separation. The next checkpoint connects product and supplier catalog data to React.

Spring Security and login are deferred at the owner's request. Product APIs currently accept direct requests without authentication, roles, sessions or CSRF tokens. They use the oldest store (ordered by creation time, then UUID). The README describes the Postman calls.

Product persistence, creation, detail lookup, listing and search are implemented for the catalog portion of REQ-02. The API integration test creates a milk product through the product route, reloads it after restart, checks store isolation and rejects invalid input and duplicate SKUs. Listing checks cover case-insensitive name/SKU searches, active status, pagination, capped page sizes and invalid parameters. The [backend README](../README.md) gives the command and walkthrough. Product tests exercise direct unauthenticated HTTP requests. The React catalog screen follows.

For each checkpoint record the requirement, concrete example, changed files, test result, remaining gap and next step. The [test plan](07_TEST_AND_TRACEABILITY.md) contains the full acceptance cases.
