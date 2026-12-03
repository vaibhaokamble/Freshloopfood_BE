# FreshLoop planning handbook

Version 1.0 | Prepared 3 December 2026 | English | Proposed implementation baseline

FreshLoop is a single-store food inventory and expiry-review application. Its learning stack is Spring Boot, React JavaScript, and PostgreSQL. This package translates the supplied 17-page project proposal into implementable requirements and a delivery sequence.

## How to use this package

Read the PRD to understand the goal. Read the FRD to understand behavior. Use the TRD, data design, and API contract together while implementing a feature. Use the UX specification to connect its screen. Use the test plan to prove it. Choose daily work from the delivery plan and follow the operations guide before release.

1. [01_PRD.md](01_PRD.md) defines users, outcomes, scope, and release acceptance.
2. [02_FRD.md](02_FRD.md) defines workflows, business rules, permissions, and acceptance criteria.
3. [03_TRD.md](03_TRD.md) defines architecture, security, transactions, scheduling, and technical decisions.
4. [04_DATA_DESIGN.md](04_DATA_DESIGN.md) defines entities, fields, constraints, relationships, indexes, and migrations.
5. [05_API_CONTRACT.md](05_API_CONTRACT.md) defines routes, payloads, errors, pagination, and retry behavior.
6. [06_UX_SPECIFICATION.md](06_UX_SPECIFICATION.md) defines screens, navigation, form behavior, and accessibility.
7. [07_TEST_AND_TRACEABILITY.md](07_TEST_AND_TRACEABILITY.md) defines test cases, expected results, and requirement coverage.
8. [08_30_DAY_DELIVERY_PLAN.md](08_30_DAY_DELIVERY_PLAN.md) defines daily tasks, learning goals, checkpoints, and GitHub practice.
9. [09_RELEASE_AND_OPERATIONS.md](09_RELEASE_AND_OPERATIONS.md) defines setup, CI, deployment, recovery, demonstration, and handover.
10. [10_REVIEW_AND_DECISION_LOG.md](10_REVIEW_AND_DECISION_LOG.md) records assumptions, document checks, unresolved decisions, and change handling.

## Status and authority

All functionality in this package is specified for development. No application, tests, deployment, forecast accuracy, or impact measurement has been verified. Acceptance criteria are future checks. Document verification confirms consistency of this package, and does not certify running software.

The supplied source is FreshLoop_Intelligent_Food_Platform_Project_Plan.pdf, 17 pages, supplied by the user from their reference folder. Its 25 modules are a long-term product map. This package chooses a smaller release around receiving, FEFO sales, expiry review, and recorded waste.

Design defaults introduced here include three roles, integer unit quantities, single-product sale requests, direct receipts instead of purchase-order approval, session authentication, a seven-day forecast window, and a conservative expiry-date cutoff. These are proposed choices that can be revised before affected code is built. PostgreSQL and React JavaScript follow the user's explicit preferences.

Competition rules, required evidence, hosting budget, daily available hours, brand ownership, and the deadline remain unconfirmed. The source's expected 2 January 2027 submission date is unverified. The relative 30-day plan does not establish an official deadline. Planning assumes approximately three focused hours daily and basic Java familiarity. Adjust milestones if that assumption differs.

## Shared vocabulary

- Product means a catalog item such as Milk 500 ml. SKU is its store-unique identifier.
- Batch means one received lot of a product with its own quantity and expiry date.
- Receipt means the recorded arrival of one batch.
- Stock movement means an immutable quantity change with its cause and actor.
- FEFO means earliest-expiring eligible stock is allocated first.
- Eligible means active product, active batch, positive stock, and expiry strictly after the store's current date.
- Potential surplus means a demand-based estimate of stock that might remain. Recorded waste means an actual disposal event.
- Acceptance criterion means an observable result used to decide whether behavior is ready.
- Idempotency means retrying the same identified request produces one business operation.

## Core workflow

Set up product and supplier -> receive dated batch -> view inventory -> record FEFO sale -> calculate expiry exposure -> manager reviews -> record any actual waste -> inspect movement history.

The first demonstrable feature is create a product, receive two batches, retrieve them after restart, and display them through React. The next feature consumes those batches through a sale.

## Document maintenance

Keep these Markdown files in the future repository's docs directory and this index linked from README. Update the affected requirement, contract, test, and task in the same change. Keep version, decision date, and reason when behavior changes. Regenerate the PDF from the edited Markdown before distributing another version.
