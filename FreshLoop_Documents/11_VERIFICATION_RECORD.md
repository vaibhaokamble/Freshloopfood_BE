# FreshLoop document verification record

## Waste recording — 4 December 2026

Final `mvnw.cmd -o -ntp -B clean verify` passed **54 tests**, zero failures/errors/skips, on disposable PostgreSQL. Fourteen WasteControllerIntegrationTest methods cover persisted cost/product snapshots and restart, blocked/expired/inactive disposal, reached-expiry validation, request/key bounds and malformed fields, shortage without borrowing from another batch, normalized same-key sequential/concurrent replay, independent disposal races, concurrent sale versus disposal, movement/audit failure rollback, zero cost and overflow, store-local midnight/date pagination and other-store isolation. Fresh V001–V007 and the existing UUID migration checks passed. A separate V006 snapshot upgrade fixture was not run. The initial fixture casing error and filtered JSON-path assertion were corrected; the final response assertion directly verifies exactly one WASTE movement with delta -2 and its wasteEventId.

Browser verification used isolated synthetic records: two packets disposed from five at unit cost 22.00 confirmed total cost 44.00, physical balance three and a Stock disposed -2 movement. A whitespace-only OTHER note was rejected. Blocked stock belonging to an inactive product could be disposed of with EXPIRED once its expiry date was reached. A proxy dropped a two-loaf disposal response after commit: original inputs stayed frozen, leaving Waste was guarded, and Retry same disposal recovered the original 44.00 result. Reconciliation confirmed three waste events, exactly one deduction per event, captured costs and final batch balances 3/2/4 matching signed movement sums.

Saved confirmation links opened disposal details and the batch ledger. Details contained no visible UUID. Product history filtering, explicit date ranges with empty results, clearing dates back to the rolling server default, actor labels and persistence after reload passed. Visual checks of entry, history and details at 360, 768 and 1280 pixels found no horizontal document overflow. `npm.cmd run build` passed. Read-only review found three frontend gaps (saved links, history actor, frozen default date range); all were fixed and re-reviewed without further findings. The rolling default omits dates from API requests, allowing server-local today to advance while preserving applied custom ranges. The application was not held open across a real midnight during browser testing.

Temporary QA services were stopped and scripts removed. Development records were untouched. The owner authorized local commits of both repositories after this verification; no push is requested. Security remains deferred, pending retry state remains memory-only, and automated React component tests, load testing, authentication, forecasts and dashboard are outside this feature.

## Sales and FEFO allocation — 4 December 2026

Final backend command `mvnw.cmd -o -ntp -B clean verify` passed **40 tests**, zero failures/errors/skips, against a fresh disposable PostgreSQL database. Thirteen SaleControllerIntegrationTest methods cover split FEFO allocation, received-date/UUID ties, captured product/price snapshots after catalog changes and restart, insufficient stock without partial writes, blocked/expired/inactive eligibility, store-midnight cutoff and history ranges, same-key concurrent replay, changed-payload conflict, competing sale keys, sale-versus-block serialization, audit/movement failure rollback, validation/overflow and cross-store isolation. Fresh Flyway V001–V006 and existing UUID migration tests passed. A separate previous-release V005 database upgrade fixture was not executed.

Read-only review found an extreme date could overflow while computing default history dates. A new regression reproduced that failure; supplied calendar years are now validated before subtraction, and the final suite includes the passing regression. The review found no other substantive issue.

Connected browser checks used synthetic data in an isolated PostgreSQL instance. A 50-packet sale at 30.00 split MILK-A 40 / MILK-B 10 and confirmed 1500.00. While one tab reviewed the remaining 25, another sold one; the first received INSUFFICIENT_STOCK, retained its quantity and corrected to 24, confirming 720.00. A proxy deliberately dropped the successful response after a four-packet sale committed. Inputs stayed frozen, navigation was guarded, and Retry same sale recovered the original 120.00 result. Final API reconciliation found five completed sales, exactly one retry-product sale with one packet left, zero milk remaining, allocation sums equal to sale quantities, and every batch balance equal to its signed movement sum. Real HTTP 201, Location, identical replay body and Idempotency-Replayed=true also passed.

Browser checks additionally covered zero-stock feedback, product-filtered history (three milk sales), unmatched history, saved detail, no visible UUIDs, persistence after reload and inventory empty-batch inspection. Stock history showed Stock received +40 and Stock sold -40. Sales layouts were inspected at 360, 768 and 1280 pixels; document widths stayed within the viewport. The frontend `npm.cmd run build` passed. Temporary QA services were stopped and scripts removed; development records were untouched. Changes remain uncommitted.

Limits: these are manual browser checks, not automated React component tests or load tests. Pending retry state stays in React memory; in-app navigation is guarded and browser reload warns, but forcing reload discards the key. Security/roles remain deferred. Waste, payments, returns, forecasts and dashboard are not implemented by this increment.

## Inventory inspection/control — 4 December 2026

Eight new `InventoryControllerIntegrationTest` methods passed in a fresh disposable PostgreSQL run. The final `mvnw.cmd -o -ntp -B clean verify` result was 27 tests, zero failures/errors/skips, BUILD SUCCESS. Test-first evidence initially returned 404 for all seven original missing status-control cases. The eighth case explicitly checks other-store batch inspection, history and review rejection. The tests cover retained physical quantities and receipt movement, version/no-op behavior, reason validation, audit history, filters, expired unblock, concurrency and rollback after injected audit failure. V005's history index applied successfully with the migration and existing UUID tests.

Real HTTP QA verified block/unblock, two audit reviews and one unchanged movement before browser work. Synthetic active/expired batches lived in a separate PostgreSQL database. Browser tests passed reason entry/confirmation, block/unblock and visible review reasons; an older tab retained its reason after a version conflict and required reload. A controlled proxy discarded a successful status response after commit: confirmation was disabled, reload recovered one saved review and the 60-unit batch still had one +60 receipt movement. Unblocking expired bread preserved ten loaves with Expiry reached eligibility. Product/status filters, unmatched results and the Include empty control worked. Internal UUIDs remained hidden.

The Inventory page was visually checked at 360, 768 and 1280 pixels, with document width no greater than viewport width. Long review text wrapped within the mobile drawer. A shared negative helper margin overlapped the new textarea; the inventory-specific override restored a measured ten-pixel gap. The final frontend production build passed after this fix. Independent read-only review found no substantive issue. Temporary QA scripts/services were removed/stopped and development data was untouched.

Security/roles, eligibility/date query filters, sales/waste deductions, automated React tests and load testing remain outside this increment. Changes are uncommitted.

Prepared 3 December 2026, with receiving implementation evidence added 4 December 2026. The first three passes below describe the original planning-document delivery.

## Pass 1 — scope coverage

Reviewed the supplied 17-page proposal against the user's Spring Boot, React JavaScript, PostgreSQL, English, detailed documentation, Markdown, PDF, daily-work, and GitHub-progress requests. The package covers product requirements, functional requirements, technical architecture, data design, API contracts, UX, verification, daily delivery, and operations. Broader source modules are recorded as later scope. Proposed choices and unconfirmed organizer requirements are explicitly recorded.

## Pass 2 — consistency and edge cases

Traced receiving, sales, waste, risk generation, and review through requirements, data, API, UI, and tests. Corrected the alert version field, early audit/idempotency migration dependencies, and supplier contact visibility. Checked permissions, FEFO ordering, conservative expiry cutoff, whole-unit quantities, currency, retries, rollback, concurrent operations, zero history, cumulative demand allocation, and stale forecasts.

Automated checks found all ten requirement identifiers, all ten acceptance identifiers, and all 46 planned test-case identifiers in extracted PDF text. The 30-day schedule is present. All Markdown code fences balance. Every local Markdown link resolves. The index contains every main document.

## Pass 3 — rendering and delivery

Generated the PDF from the same eleven Markdown documents. Extracted text from all 38 pages with no empty pages. Rendered all 38 pages and visually inspected their contact sheets for clipping, spacing, readable headings, and page flow. Programmatic character-boundary inspection found zero out-of-bounds characters. PDF tables are presented as labeled rows to preserve legibility. Markdown retains its tables.

The package includes approximately 13,600 words across eleven main documents. The combined Markdown file contains the same eleven documents in reading order. This verification record is an additional Markdown file. The archive is checked for CRC integrity and expected membership after creation.

## Remaining implementation work

The latest catalog maintenance evidence appears below; the original planning-delivery limits are retained for chronology.

At the original document-delivery checkpoint, these were proposed specifications and no running application was included. Catalog and receiving have since been implemented in separate backend/frontend repositories. Forecasts, sales, waste, permissions, hosting, impact and competition details are not established by the receiving checks below.

## Receiving implementation — 4 December 2026

The backend uses UUID entities, Lombok, feature responsibility packages and Spring Data derived repository methods. Migration V004 was exercised on fresh PostgreSQL 17.12, and the earlier numeric-to-UUID migration test still passes. Hibernate mapping verification exposed and led to corrections for duplicate logical join-column names and the CHAR(64) payload hash JDBC type.

The final `mvnw.cmd -o -ntp -B clean verify` run passed all 13 tests with zero failures, errors or skips, including eight receiving methods. Receipt restart/reconciliation, same-key replay after expiry, simultaneous retries, competing duplicate batches, validation, inactive catalog records, cross-store resources and injected movement failure/transaction rollback were checked. The actual TCP HTTP receipt/replay test passed with 201 Created, Location and Idempotency-Replayed headers and identical original/replayed bodies. Maven produced the runnable backend JAR. Surefire reports are under target/surefire-reports and can be regenerated using the README's dedicated test-database setup.

The production frontend build passed. Browser tests against a separate disposable database saved a 40-unit batch and a 60-unit batch with different expiry dates. A controlled proxy discarded the second success response after commit. Retry same receipt recovered the saved result, and detail showed one +60 movement. A duplicate batch attempt preserved form values, history loaded, and the batches remained after reload. Receiving fit at 360, 768 and 1280 pixels without horizontal page overflow. QA records did not use the owner's development database.

The first QA backend run returned persistence errors with insufficient diagnostic detail. A clean rebuilt/restarted backend passed direct HTTP and browser receiving checks without recurrence. Server-side persistence exceptions now retain their stack trace with the correlation ID; clients receive a generic safe message. The original transient error's root cause was not established, so it is not described as a proven fix.

Security remains explicitly deferred. The disabled development actor is an audit identity, not authentication. Full browser automation, React component tests, load tests, backups/restores, block/unblock, sales, waste and release-wide permission checks remain outside this receiving verification.

## Catalog CRUD implementation — 4 December 2026

### Later detail-screen cleanup

The owner requested hiding visible UUIDs in product, supplier and received-stock details and testing before implementation. A fresh disposable PostgreSQL run passed all 19 backend tests before the display change. Direct HTTP calls verified product/supplier/batch identifiers and the linked 40-unit movement. Browser baselines reproduced Product ID, Supplier ID and Receipt ID rows. The three rows and their unused CSS rule were then removed; API/database UUIDs and backend code remained unchanged.

After the edit, all three rendered dialog texts contained no UUID. Product business fields, supplier contact details and batch facts/history remained correct. Product edit navigation loaded its saved values with SKU/unit protection intact. Supplier deletion confirmation retained the correct record name and was cancelled without deleting it. Escape restored focus to the supplier View button. Each detail drawer fit the 360-pixel viewport without horizontal page/dialog overflow. The production frontend build and whitespace check passed. The checks used synthetic data and temporary QA services; no personal development data was changed. This display-only cleanup did not rerun browser write operations or introduce React component tests.

`CatalogMaintenanceIntegrationTest` was written before the new endpoints. Its original four tests failed with HTTP 405 for the missing operations, then passed after implementation. Two additional concurrency cases check competing edits and product/supplier deletion racing a receipt. The final `mvnw.cmd -o -ntp -B clean verify` run passed all 19 tests with zero failures, errors or skips. Six methods cover maintenance, while the prior 13 tests retain receiving/catalog/migration coverage. Surefire reports are under target/surefire-reports.

The production frontend build passed after formatting. Browser checks used synthetic records in a separate PostgreSQL database and QA services on ports 8081/5174. Editing an unused product changed its name, unit and price while preserving SKU. Deleting unused products and suppliers refreshed the lists and counts. Referenced product and supplier deletion produced their specific conflict messages and an Edit & deactivate action. The product's unit became read-only after receiving. Product deactivation left the original 40-unit batch readable with PRODUCT_INACTIVE eligibility. Supplier detail displayed saved contact data. The deletion drawer fit at 360 pixels without horizontal document overflow. A separate read-only code review found no substantive issues.

The owner approved README, API contract and feature progress updates. No new schema migration or dependency was required for maintenance. Changes remain uncommitted. Automated React component tests, new CRUD-specific browser version-conflict scenarios and release-wide security/load checks were not run; backend stale-version and concurrency tests passed. No personal development records were deleted during QA.
