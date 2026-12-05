# Technical Requirements Document

## Current implementation checkpoint

Spring Security is deferred during local feature development, as requested on 4 December 2026. Product APIs currently accept unauthenticated calls and use the oldest store (ordered by creation time, then UUID). The security design below remains the target for the later authentication feature.

The implemented daily scheduler checks the store timezone at 06:00 each minute and skips a business date that already has a successful run. Manual and scheduled generation share the same single-instance execution lock and transactional actor → store lock order. V010 permits SCHEDULED runs and constrains one successful scheduled run per store/day. A missed 06:00 is not backfilled. The dashboard reads live operational totals and the latest successful analysis separately; it does not present estimates as recorded money. Multi-instance run coordination and release scheduling remain separate follow-up work.

## Architecture and boundaries

Use a modular Spring Boot monolith, a React JavaScript client, and PostgreSQL. Serve the production client and API behind one HTTPS origin. During development Vite proxies /api requests to the backend. The browser calls the API and never connects directly to the database.

Organize backend code by feature with controller, request/response DTO, service, repository, and entity where each is needed. Shared configuration contains security, clock, error mapping, and request correlation. Controllers validate shape and delegate. Services enforce business rules and own transactions. Repositories own persistence and locking. Map entities to DTOs explicitly to prevent unintended fields or lazy relations reaching JSON.

Suggested feature packages are auth, catalog, supplier, inventory, sales, risk, waste, dashboard, audit, and settings. Start with catalog and inventory and add other packages when implementing their tasks. Keep the frontend's pages, API functions, and shared forms easy to locate. A single API wrapper manages credentials, CSRF headers, and typed-by-convention error objects.

## Toolchain baseline

Use Java 21, Maven wrapper, a supported stable Spring Boot release selected through Spring Initializr, Spring Web, Validation, Data JPA, Security, PostgreSQL driver, Flyway, and Actuator. Use React JavaScript with Vite, fetch, and a router. Add a chart library only when a chart is implemented.

Select compatible exact versions at initialization and commit the Maven configuration, wrapper, frontend lockfile, and container tags. Confirm Vite's required Node version before installation. The documentation is an architecture specification rather than a dependency compatibility test. PostgreSQL is the sole target database for this release. Integration tests use the same major version as the chosen deployment.

## Authentication and security design

Use Spring Security server sessions. Store BCrypt password hashes. Bootstrap three demo users from environment-provided secrets or a local-only seed command. Never embed public reusable credentials in release documentation. Disable default test accounts outside the demo environment.

Set the session cookie HttpOnly, Secure on HTTPS, SameSite=Lax, and a bounded lifetime. Proposed idle timeout is 30 minutes. Rotate the session at login, invalidate on logout, and return 401 for protected API calls with no valid session. Use framework CSRF protection for writes. Expose a token through GET /api/v1/auth/csrf and use its returned header name and token for write requests. Fetch a fresh token after login and logout as required by the framework integration.

Apply role rules at request and service boundaries. Resolve the user's store from the session. Write DTOs contain no client-selectable ownership field. Query records by both ID and store. Return 404 for an unknown or inaccessible object. Restrict database credentials to the application database. Parameterize queries and cap request sizes, list sizes, and text lengths. Render user-entered text as text. Keep CORS limited to configured development origins when a proxy is unavailable.

Login rate limits are proposed at ten failed attempts per account/source combination per fifteen minutes with generic failure responses. Use a bounded in-memory limiter for the single-instance release and document reset on restart. No secret, password, session cookie, or complete request payload is logged. Provide a correlation ID for sanitized errors.

## Transaction and concurrency design

Use one product row as an inventory mutex. Before a receipt, sale, waste entry, or batch status change, acquire a PostgreSQL row lock on that product inside a transaction, scoped to the authenticated store. Read mutable batch state only after obtaining the lock. All inventory writers follow this order. This serializes the small-store workflow and avoids inconsistent allocation when batches are inserted concurrently. For any future multi-product operation, acquire product locks by ascending ID.

At PostgreSQL READ COMMITTED isolation, the service waits for the product lock, then loads current batches and checks balances and eligibility. Update batch quantities, create business event, write signed movements and audit, and save the idempotent result in the same transaction. Constraints are a final defense. An unexpected exception rolls back all writes. Lock timeout or deadlock returns a retryable 409 without partial success. Limit lock wait, proposed at five seconds, and transaction duration, proposed at ten seconds. No remote network call occurs while the transaction holds locks.

Spring Data repository lock metadata can express a pessimistic lock. Verify generated SQL against PostgreSQL and keep the lock active through the service transaction. Framework metadata and PostgreSQL locking behavior are described in the official sources linked below.

## Idempotency contract

Require Idempotency-Key for receipts, sales, and waste. Scope it by store, user, operation, and key. The client generates it once when creating a submission intent and retains it through transport retries. Canonical validated payload hashing ignores JSON property order. Store a hash, resource reference, HTTP status, and response JSON.

The current receiving transaction locks its actor row before checking the scoped request key. This serializes retry checks for that actor using derived repository methods. A complete matching record replays the original response before current product/date checks. A different normalized payload returns 409 IDEMPOTENCY_CONFLICT. A failed transaction leaves no idempotency record, so the same submission can be retried. After the retry check, lock the product, read-lock the supplier, and lock the store last when incrementing inventory_revision. Keep these lock orders when extending stock writes. Keep request records throughout the demo release. A key shared by different endpoints has separate operation scope.

While security is deferred, V004 seeds a disabled local-development account per existing store. Receiving uses that actor's UUID and labels it Local development. Its password cannot authenticate. Session-based actor resolution will replace the development resolver. This actor lock serializes development receiving requests across products. The product lock remains the inventory mutex, and the store lock protects revision increments. No repository contains handcrafted SQL or JPQL.

## Forecast and scheduled analysis design

Inject a Clock and store timezone so tests control today. Aggregate sales over completed local dates using instant boundaries derived from the zone. Use BigDecimal for D, allocations, percentages, and money with documented rounding. Keep internal demand precision of at least six decimal places and round response estimates to two. Persist the inputs and policy version.

A single analysis coordinator handles manual and scheduled runs. The current single-instance implementation uses a nonblocking execution lock; manual contention returns 409 ANALYSIS_RUNNING and scheduled contention is skipped. Publication locks the actor then store rows, reads committed inputs after those locks, creates one generation and its per-batch snapshots, reconciles alerts, and marks it complete atomically. On failure it rolls back and records the failed attempt separately. Multi-instance execution coordination remains a release task. Dashboard selects the latest COMPLETE generation.

Record the input inventory revision from store state in each generation. All inventory writes and product selling-price/status changes increment that revision in their transaction. At display, a different current revision or a different local business date marks the generation STALE. Never present a partially written generation. Readers display the timestamp and stale state while another run is processing.

Use the store's saved timezone for the 06:00 local trigger. On restart, if today's run is missing, expose that state and permit a manual run. A configurable startup catch-up can be added after duplicate-run tests pass.

## Nonfunctional targets and checks

- Reliability requires no negative quantity, no partial sale, no duplicate committed movement, and exact ledger reconciliation.
- Demonstration load target is 1,000 products, 10,000 batches, and ten simultaneous users. This is a proposed test dataset rather than a measured capacity.
- Proposed performance targets are p95 under one second for list/detail and under two seconds for a normal write on a documented local test machine, excluding cold startup and lock contention. Measure 100 warm requests and record dataset and hardware. Correctness takes priority under contention.
- List page size defaults to 20 and is capped at 100. Search length is capped at 100 characters. Avoid fetching unbounded nested collections.
- Health endpoints distinguish process liveness from database readiness. Expose management details only to authorized operators.
- Log structured events with correlation ID, operation, actor ID, duration, and outcome. Audit business changes in the database.
- Target keyboard-operable forms, associated labels, clear errors, visible focus, and useful small-screen layouts. Verify the complete core journey with keyboard navigation.

## Technical decisions and extension seams

The product lock trades parallel writes for simpler correctness in one store. Session authentication fits same-origin deployment. Direct receipts reduce purchasing administration. Single-product sales keep the allocation transaction explainable. Integer quantities make inventory arithmetic predictable. Baseline forecasting keeps estimates inspectable. Multi-tenancy, background queues, Redis, machine learning, and payment processing require later evidence of need.

## Official technical references

Spring Data supports repository lock metadata. Use the selected release's compatible reference when implementing. [Spring Data JPA locking](https://docs.spring.io/spring-data/jpa/reference/jpa/locking.html)

PostgreSQL documents row locks and deadlock behavior underlying the transaction strategy. [PostgreSQL explicit locking](https://www.postgresql.org/docs/current/explicit-locking.html)

Spring Security provides CSRF protection and documents SPA integration details. [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)

React's state guidance supports keeping submission state and derived view data coherent. [React state management](https://react.dev/learn/managing-state)
