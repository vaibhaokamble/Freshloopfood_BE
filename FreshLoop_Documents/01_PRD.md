# Product Requirements Document

## Product purpose

FreshLoop helps a small food retailer maintain traceable batch stock, rotate eligible inventory in expiry order, and review likely surplus early. The first release serves one store and one storage location. The product provides visible calculations and recorded human decisions.

## Problem and proposed value

A total quantity hides differences between deliveries. Forty milk packets expiring soon and sixty arriving later need separate treatment. Staff need the batch history, a reliable selling sequence, and a view of expiry exposure. FreshLoop connects receiving, sales, batch balances, a simple demand baseline, and a manager review queue.

The distinctive demonstration is a complete chain of evidence. A receipt increases a batch, a sale consumes the earliest eligible batches, and a forecast explains which remaining quantities need review. The manager can inspect the underlying inputs and record a decision.

## Users and situations

- ADMIN is the store owner or developer maintaining the catalog, supplier records, settings, demo users, and all store workflows.
- MANAGER receives stock, records sales and waste, controls batch availability, and resolves review alerts.
- CLERK views the catalog and batches, records sales, and reads their allocation result. They cannot change stock through receiving or waste entry.

There is one configured store. Each authenticated account belongs to it. A role is assigned through a controlled seed or administrative script for this release. A user-management screen is a future addition.

## Product objectives and measurement

1. Make every quantity change traceable to a receipt, sale allocation, or waste event. Measure through ledger reconciliation with zero discrepancies in the demo dataset.
2. Make FEFO explainable. Every completed demo sale displays its batch allocation and passes expiry and stock eligibility checks.
3. Make review priorities understandable. Every computed forecast shows its lookback dates, observation count, units sold, average demand, horizon, and calculation time.
4. Make the application reproducible. A reviewer can start a fresh environment from the documented process and complete the core workflow.
5. Support learning. The developer can explain a request from React through validation, transaction, database changes, and response.

Actual waste reduction, revenue recovered, and forecast accuracy require observed data after use. The competition demo uses clearly labeled synthetic data.

## Scope and priorities

### Must deliver

- REQ-01 session login, logout, and server-enforced ADMIN, MANAGER, CLERK permissions.
- REQ-02 product catalog with SKU, display name, unit, price, and active status; minimal supplier list.
- REQ-03 one-batch receipt with quantity, supplier, batch code, receipt date, and expiry date.
- REQ-04 inventory view and append-only movement history with reconciled balances.
- REQ-05 single-product sale with FEFO allocation, atomic stock deduction, and safe retry.
- REQ-06 expiry review and seven-day baseline forecast with multi-batch demand allocation.
- REQ-07 manager review states and an actual waste event with traceability.
- REQ-08 dashboard showing defined metrics and data timestamps.
- REQ-09 tests for stock integrity, role boundaries, forecast calculations, and the complete user journey.
- REQ-10 reproducible startup, daily GitHub progress, release evidence, and a working local demonstration.

### Should deliver after the core path works

- Scheduled daily analysis with visible success/failure state.
- Accessible search and pagination on large lists.
- Audit viewer, dashboard trend chart, and deployed HTTPS demonstration.

### Later releases

Purchase-order approvals, multiple stores, warehouse transfers, customer accounts, returns, manual stock corrections, partner redistribution, notifications, CSV import/export, weighted goods, cart checkout, online payments, advanced forecasting, and another database engine.

The first release records direct receipts, allowing the receive-to-sale path to work before purchasing administration is added. No automatic discount, purchase, or donation operation is specified.

## User stories and release outcomes

- As a manager, I can receive a batch and see its balance so staff know what arrived.
- As a clerk, I can submit a sale and inspect allocated batches so stock rotation is visible.
- As a manager, I can inspect expiry exposure and calculation inputs so I can decide what to review.
- As a manager, I can record waste with a reason so actual disposal can be compared with estimates.
- As an administrator, I can inspect the stock ledger and access controls so changes remain accountable.

Release acceptance requires one clean run that creates a product, receives two batches, completes a split FEFO sale, shows updated balances and history, generates risk, records a review, records waste, and demonstrates an unauthorized action being rejected.

## Delivery constraints and tradeoffs

Use Spring Boot, React JavaScript, PostgreSQL, one backend deployment, and one database. Favor a complete tested workflow within a month. Unit quantities are whole counts. INR prices use exact decimal arithmetic. Dates use the configured store timezone. The forecast is a transparent historical baseline.

Deployment and CI depend on access to hosting and container support. The local demo remains a delivery target. Keep a recorded backup demo and verified setup instructions.

## Risks and mitigation

- Too many modules can prevent completion. Protect the four-step inventory story and use the later-release list for additional ideas.
- Weak sales history can produce misleading estimates. Show observation days and LOW confidence below seven completed days.
- Simultaneous sales can oversell. Test transaction locking with a real PostgreSQL instance.
- A forecast can double-count demand across batches. Allocate cumulative product demand in FEFO order as specified in FRD.
- A busy final week can hide setup failures. Run a clean-start rehearsal by day 27.
- Competition expectations can differ. Record the official rules and deadline when obtained and adjust evidence tasks.

## Completion definition

The release is ready when must-have acceptance checks pass, critical defects are closed, setup succeeds from a clean database, sample records are labeled, documentation matches actual behavior, and the developer can demonstrate the flow. Any unfinished should-have item is recorded in release notes with its user effect.
