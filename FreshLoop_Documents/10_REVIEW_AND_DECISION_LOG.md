# Review record, assumptions, and change control

## Document review scope

This package is based on the supplied FreshLoop project-plan PDF and the user's explicit stack and language preferences. It specifies planned behavior. Document checks do not establish successful application tests. A separate generated verification record reports the checks performed on the delivered files.

## Proposed decisions introduced in this package

| Decision | Proposed default | Reason and consequence |
| --- | --- | --- |
| D01 | One store and location | Keeps the first release demonstrable within a month |
| D02 | PostgreSQL only | Matches the user's selected database |
| D03 | React JavaScript | Matches the user's frontend preference |
| D04 | ADMIN, MANAGER, CLERK | Gives clear permissions without a role editor |
| D05 | Direct one-batch receipt | Starts the inventory story before purchase-order approvals |
| D06 | Whole-unit quantities | Supports packets/bottles and simpler invariants |
| D07 | One-product sale per request | Keeps allocation and retry behavior inspectable |
| D08 | Secure server session | Fits a same-origin single-instance deployment |
| D09 | Seven completed calendar days | Gives a transparent first demand baseline |
| D10 | Three-day near-expiry review window | Configurable operational default |
| D11 | Ineligible on recorded expiry date | Conservative demonstration cutoff pending store confirmation |
| D12 | Product-row locking for all stock writes | Maintains one valid serial inventory history |
| D13 | Manual review and actual waste entry | Records distinct decisions and physical events |
| D14 | Java 21 and selected stable dependencies | Exact compatible versions are pinned during setup |
| D15 | Thirty-day relative plan, about three hours daily | Workload assumption awaiting user adjustment |
| D16 | INR and Asia/Kolkata store default | Matches the source's currency examples and user time context; actual store settings need confirmation |

Changes to these choices can be made before implementation. A decision that changes stock semantics needs FRD, data, API, and test updates together.

## Reconciliation with the supplied PDF

The source offers 25 long-term modules and a broad MVP candidate. This package chooses the core stock workflow and explicitly defers full purchasing, returns, redistribution, multi-tenancy, additional databases, and advanced ML. The PDF's dashboard example includes a generic total-unit card; this package uses counts and per-product quantities to avoid combining unlike units. The source's single-batch forecast example is preserved and extended with cumulative multi-batch demand allocation.

The source's expected 2 January 2027 deadline is unverified and remains unverified here. Its proposed company branding and competition details have not been independently confirmed. No competition result, brand availability, implemented feature, or impact figure is claimed.

## Open decisions and dependencies

- Confirm official competition requirements before scheduling final submission or adding evidence-specific work.
- Confirm available daily hours and existing Java/React knowledge before fixing calendar dates.
- Select exact dependency and database versions at project initialization, then verify compatibility in a clean build.
- Confirm integer packaged goods, sale-date cutoff, currency, timezone, and forecast observation assumptions with a target store before operational use.
- Decide hosting provider and spending limit before paid deployment. Local release preparation can proceed independently.
- Define returns, corrections, purchase orders, retention, and multiple-store behavior before adding their UI or APIs.

## Review pass 1 — requirements coverage

Check the user goal against product scope, FRD, architecture, data model, API, UI, verification, delivery, and operations. Each REQ-01 through REQ-10 has an acceptance criterion and planned evidence. Capture unresolved assumptions explicitly. Ensure daily work and daily GitHub progress have a place in the delivery plan.

## Review pass 2 — cross-document and edge-case consistency

Compare role permissions, field names, date cutoff, quantity units, money handling, forecast lookback, and alert states across documents. Trace receipt, sale, and waste from payload to transaction, ledger, response, screen, and test. Check duplicate retries, insufficient stock, concurrent writes, zero history, stale analysis, and batch demand double-counting. Keep explicit distinction between estimated exposure and recorded disposal.

## Review pass 3 — delivery and presentation

Verify every Markdown file is present, linked from the index, and readable. Generate the PDF from the same Markdown content. Inspect rendered PDF pages for clipping and unreadable code. Check PDF text extraction and page boundaries. Package the Markdown files, PDF, and verification record into one archive and open that archive to verify membership.

## Change record template

```text
Date and author:
Decision or requirement affected:
Old behavior:
New behavior and user reason:
Affected documents, endpoints, schema, screens, and tests:
Migration or compatibility impact:
Verification performed:
Remaining uncertainty:
```

## Feature completion record template

```text
Requirement and acceptance criterion:
Implementation commit:
Actual checks and outcomes:
Observed UI result:
Known gap or blocked environment dependency:
Documentation updated:
Next task:
```
