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

Daily scheduling and dashboard metrics are implemented and verified on 5 December 2026. Trace `DailyAnalysisScheduler → AnalysisService → AnalysisGenerationService` for scheduled publication and `DashboardController → DashboardService → derived repositories` for live metrics plus the latest complete exposure. V010 allows SCHEDULED runs and guards one scheduled COMPLETE row per store/day. The final disposable PostgreSQL suite passed 88 tests; the frontend build and three formatter tests passed. Isolated browser checks covered populated values, navigation, waste date filter/reset and 360/768/1280 pixel widths. Release preparation and Spring Security remain open.

Alert episodes and manager review are implemented and verified on 5 December 2026. Trace `AnalysisGenerationService → AlertConditionService → AlertRepository/AlertReviewEventRepository` for atomic condition reconciliation, then `AlertController → ReviewAlertRequest → AlertReviewService` for versioned review, and React `features/risk/AlertQueue` and `AlertDetail` for the manager flow. V009 adds UUID keyed episodes and immutable event history. The final suite passed 86 backend tests; the frontend build and three formatter tests passed. Browser checks covered acknowledge/resolve/history, filters, hidden UUIDs and responsive widths. Scheduling and dashboard now follow in the checkpoint above; Spring Security remains deferred. See the verification record.

Demand analysis and Risk Review are implemented and verified on 5 December 2026. Trace AnalysisController -> RunAnalysisRequest -> AnalysisService/AnalysisGenerationService -> DemandForecast and derived repositories, then RiskReviewService and React features/risk. Exact cumulative allocation is classified before snapshot rounding. V008 publishes immutable generations and preserves the last success on failure; freshness checks revision and store midnight. All 83 backend tests, three frontend formatter tests, production build and connected browser/recovery/responsive checks passed. The owner authorized local commits after verification. See the analysis plan and verification record.

The alert module followed this analysis checkpoint. Daily scheduling and dashboard metrics are now covered above. Authentication remains deferred.

Waste recording is implemented and verified on 4 December 2026. Trace WasteController -> CreateWasteRequest -> WasteService -> derived repositories and React entry/confirmation/history/detail. V007 links immutable cost/product snapshots to a negative WASTE movement. Disposal can remove expired/blocked/inactive stock, but never more than physical balance. The final suite passed 54 tests, including 14 Waste methods; frontend build, browser flow/recovery/reconciliation and responsive widths 360/768/1280 passed. The owner authorized local commits of both repositories after verification, including previously completed uncommitted modules. See the Waste plan and verification record.

Next module: demand analysis and expiry-risk calculation, using completed sales history, observation dates and reconciled stock. Build and verify the calculation/backend before connecting Risk Review UI. Authentication remains explicitly deferred; no forecasting or dashboard completion is claimed here.

Sales is implemented end to end and verified on 4 December 2026. Trace SaleController -> CreateSaleRequest -> SaleService -> derived repositories, then the React Sales entry/review/history/detail components. V006 stores immutable catalog/price snapshots and ordered allocations; negative SALE movements reconcile with physical balances. Server-side FEFO, actor/product/store locks, audit/revision and idempotent replay share one transaction. A 50-unit sale split 40 + 10, competing requests could not oversell, and a lost response recovered without duplicate deductions. All 40 backend tests (13 sales methods), production frontend build, browser flow and 360/768/1280 layouts passed. Read-only review's extreme-date issue was fixed with a regression. See the sales plan and verification record. Changes remain uncommitted.

The earlier Sales checkpoint led into Waste, now completed above. Forecasting/dashboard follow these inventory transaction modules. Earlier checkpoint paragraphs preserve their original test counts.

Inventory inspection/control is implemented and verified on 4 December 2026. The Inventory screen and receiving batch details support product/status/empty-stock filters, separate physical/review/eligibility labels, required-reason block/unblock confirmations and paginated review history. Eight inventory tests passed in the original 27-test backend suite and remain passing in the current 40-test suite. Browser checks covered two-tab stale reviews, lost response after commit with safe reload, block/unblock, retained quantities/movements, product/status filters, empty results, expiry protection and 360/768/1280 layouts. Independent code review found no substantive issue. V005 indexes status-review history. Eligibility/date filters are a later enhancement. Sales now uses the established product lock and eligibility rules. Authentication remains deferred at the owner's request.

Catalog maintenance is also complete. Products support partial editing, activation/deactivation and unused deletion. Suppliers support detail/create/search/update and unused deletion. Referenced entries remain available for deactivation, SKU stays fixed and unit locks after receiving. Its six integration tests and browser CRUD/history checks remain part of the verified foundation for inventory and sales.

Receive Stock now connects React delivery entry, confirmation, expiry-ordered batches and stock history to the Spring Boot inventory module. Each receipt commits a batch, positive movement, audit event, completed retry response, first product observation date and store revision together. Repositories use derived methods, UUID identifiers and database row locks. The disabled local-development actor identifies writes while authentication is deferred.

Verification on 4 December 2026 used disposable PostgreSQL databases. The final backend suite passed 13 tests, including eight receiving cases for real HTTP headers, restart, validation, concurrency, replay, isolation and rollback. Browser testing saved 40 and 60 units with separate expiries, simulated losing the response after the 60-unit commit, recovered it through the same-key retry with one stock movement, rejected a duplicate batch with retained values, opened stock history and reloaded the saved batches. Receiving layouts fit at widths of 360, 768 and 1280 pixels. The frontend production build passed. See the verification record for the evidence and remaining limits.

The catalog screens and Supplier API are also implemented and verified. Richer eligibility filters, waste, forecasts and dashboard remain later work. Login and permissions remain deferred until the owner chooses to restore Spring Security. Complete each feature's review before selecting the next module.

The Supplier API implements creation, case-insensitive name search, pagination and version-checked partial updates. Optional contact fields can be cleared, omitted fields are preserved, and deactivation keeps the record available for history. The integration test covers saved data after restart, invalid input, stale versions and store separation. Its React screen is connected.

Spring Security and login are deferred at the owner's request. Product APIs currently accept direct requests without authentication, roles, sessions or CSRF tokens. They use the oldest store (ordered by creation time, then UUID). The README describes the Postman calls.

Product persistence, creation, detail lookup, listing and search are implemented for the catalog portion of REQ-02. The API integration test creates a milk product through the product route, reloads it after restart, checks store isolation and rejects invalid input and duplicate SKUs. Listing checks cover case-insensitive name/SKU searches, active status, pagination, capped page sizes and invalid parameters. The [backend README](../README.md) gives the command and walkthrough. Product tests exercise direct unauthenticated HTTP requests, and the React catalog screen is connected.

For each checkpoint record the requirement, concrete example, changed files, test result, remaining gap and next step. The [test plan](07_TEST_AND_TRACEABILITY.md) contains the full acceptance cases.
