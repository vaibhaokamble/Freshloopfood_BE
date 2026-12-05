# REST API contract

## Current development state

The owner deferred Spring Security on 4 December 2026. Implemented catalog, receiving, inventory, sales, waste, analysis, risk, alert and dashboard routes accept unauthenticated calls and use the oldest store (ordered by creation time, then UUID). Login, roles, session cookies and CSRF requirements below describe the planned secured release. The daily analysis trigger is implemented; the README documents the current Postman workflow.

## Conventions

Implemented product success responses use `ApiResponse<T>` with status, message and data. Creation uses HTTP 201 and status=201 with message="Product created successfully.". Detail and listing use HTTP 200 and status=200. The product object and page object shown below appear inside data. Creation also returns Location. Errors keep the error contract defined below.

Base path is /api/v1. JSON property names use camelCase. IDs are UUID strings, such as "7b605045-6790-4b4b-9b83-77aacd2b7891". Money and calculated decimal fields are decimal strings such as "30.00". Input quantities are JSON integers bounded to 1..1000000. Output IDs must be treated as opaque strings. Timestamps use ISO 8601 UTC; business dates use YYYY-MM-DD. Content-Type is application/json except the login form request.

Protected calls use the session cookie. All writes, including login/logout, include the CSRF header returned by the token endpoint. Require Idempotency-Key on receipt, sale, and waste creation. Apply the FRD role matrix to every route. There is no client-selectable store parameter.

## Endpoint inventory

| Method and route | Purpose | Role | Success |
| --- | --- | --- | --- |
| GET /auth/csrf | Obtain token and header name | Public | 200 |
| POST /auth/login | Form username/password login | Public + CSRF | 200 |
| GET /auth/me | Current user/store/role | All roles | 200 |
| POST /auth/logout | Invalidate session | All roles | 204 |
| GET /products | Search/paginate catalog | All roles | 200 |
| POST /products | Create catalog item | ADMIN | 201 |
| GET /products/{id} | Product detail | All roles | 200 |
| PATCH /products/{id} | Edit name/price/active with version | ADMIN | 200 |
| DELETE /products/{id}?version=N | Delete unused product | ADMIN | 200 |
| GET /suppliers | Search/paginate suppliers | All roles | 200 |
| POST /suppliers | Create supplier | ADMIN | 201 |
| GET /suppliers/{id} | Supplier detail | ADMIN/MANAGER | 200 |
| PATCH /suppliers/{id} | Edit contact/active with version | ADMIN | 200 |
| DELETE /suppliers/{id}?version=N | Delete unused supplier | ADMIN | 200 |
| POST /receipts | Receive one batch | ADMIN/MANAGER | 201 |
| GET /receipts/context | Store timezone, business date and actor label | ADMIN/MANAGER | 200 |
| GET /receipts/{id} | Read saved receipt | ADMIN/MANAGER | 200 |
| GET /batches | Filter inventory | All roles | 200 |
| GET /batches/{id} | Batch detail | All roles | 200 |
| PATCH /batches/{id}/status | Block/unblock with reason | ADMIN/MANAGER | 200 |
| GET /batches/{id}/status-changes | Paginated status review history | ADMIN/MANAGER | 200 |
| GET /batches/{id}/movements | Append-only history | ADMIN/MANAGER | 200 |
| POST /sales | Single-product FEFO sale | All roles | 201 |
| GET /sales/availability?productId=UUID | Informational eligible quantity and current price | All roles | 200 |
| GET /sales | Store sale history | All roles | 200 |
| GET /sales/{id} | Sale with allocations | All roles | 200 |
| POST /waste | Record actual disposal | ADMIN/MANAGER | 201 |
| GET /waste | Waste history | ADMIN/MANAGER | 200 |
| GET /waste/{id} | Immutable disposal and captured cost | ADMIN/MANAGER | 200 |
| POST /analysis-runs | Run current analysis synchronously | ADMIN/MANAGER | 201 |
| GET /analysis-runs/latest | Latest run and freshness | ADMIN/MANAGER | 200 |
| GET /risk | Latest complete snapshot page | ADMIN/MANAGER | 200 |
| GET /alerts | Review queue | ADMIN/MANAGER | 200 |
| PATCH /alerts/{id}/review | Acknowledge/resolve | ADMIN/MANAGER | 200 |
| GET /alerts/{id}/history | Immutable review events | ADMIN/MANAGER | 200 |
| GET /dashboard | Defined operational metrics | ADMIN/MANAGER | 200 |
| GET /audit | Paginated audit events | ADMIN/MANAGER | 200 |
| GET /settings | Store time and thresholds | ADMIN/MANAGER | 200 |
| PATCH /settings | Update near-expiry threshold with version | ADMIN | 200 |

Only GET requests are safe to prefetch. Creation responses include a Location header for their resource where a detail route exists. Analysis creation returns its result inline. Idempotent replays return the original status and response plus Idempotency-Replayed: true. Analysis runs use a store execution lock and a fresh generation per successful request. They do not require the write-operation idempotency key.

## Listing and filtering

Implemented inventory filters are productId, status=ACTIVE/BLOCKED, includeEmpty, page and size. Status is the manual review state, distinct from computed eligibility. Unknown status returns 400; page size is capped at 100. Eligibility and expiresBefore filters in the planned full contract below are not implemented in this increment. Physical quantities and page totals are filtered in PostgreSQL through derived methods, not after pagination.

Use page=0, size=20, with size capped at 100. Product and supplier q filters have a 100-character limit. Product supports active=true/false. Batches support productId, status, eligibility, expiresBefore, and includeEmpty. Default batch listing includes positive physical quantities and indicates eligibility. FEFO ordering is expiry, receipt date, ID. Sales and waste support from and to business dates, inclusive, with a maximum range of 366 days. Convert the inclusive end date into the next local midnight instant. Invalid ranges return 400.

Allow only documented sort values, such as name, sku, expiresOn, and createdAt. Use a stable ID tie-breaker. Default history order is newest first. Alerts support status and type. Risk supports band and productId and always identifies the selected run. No successful run gives an empty page with analysisState=NOT_RUN.

```json
{
  "items": [],
  "page": 0,
  "size": 20,
  "totalElements": 0,
  "totalPages": 0
}
```

## Authentication examples

GET /auth/csrf returns {"headerName":"X-CSRF-TOKEN","token":"<runtime token>"}. The actual header name follows the configured Spring Security token repository. Login sends application/x-www-form-urlencoded username and password with that header and cookies. A successful response uses the same safe shape as /auth/me, for example {"id":"00000000-0000-4000-8000-000000000001","username":"manager","role":"MANAGER","store":{"id":"00000000-0000-4000-8000-000000000001","name":"FreshLoop Demo"}}. No password data is returned. Login failure uses 401 AUTHENTICATION_FAILED. Rate limit uses 429 with Retry-After.

## Product and supplier payloads

Catalog maintenance is implemented. Product PATCH also accepts unit before the first receipt, plus name, sellingPrice, active and required version. Omitted fields remain unchanged; explicit null for required fields is invalid. Unit changes after receiving return 409 UNIT_LOCKED, while unchanged unit is accepted. SKU is immutable. Actual product changes increment inventory revision; identical/version-only updates preserve product version.

DELETE /products/{id}?version=N and DELETE /suppliers/{id}?version=N require a nonnegative version from the latest record. Unused deletion returns ApiResponse with status=200, a descriptive message and data=null. Unknown/other-store IDs return 404, stale versions return 409 VERSION_CONFLICT, and references return 409 PRODUCT_IN_USE or SUPPLIER_IN_USE. Referenced records must be deactivated with PATCH. Row locks and foreign keys coordinate deletion with receiving. Supplier POST returns Location for its implemented GET /suppliers/{id} detail route. These routes remain unauthenticated while security is deferred.

```json
{
  "sku": "MILK-500",
  "name": "Milk 500 ml",
  "unit": "packet",
  "sellingPrice": "30.00"
}
```

Product response adds id, active, observationStartDate, version, createdAt, and updatedAt. PATCH accepts name, unit, sellingPrice, active, and required version, with the unit/history rules above. Unknown or immutable fields return 400. Supplier creation accepts name and optional contactName, email, and phone. Supplier response adds id, active, version, and timestamps. CLERK list responses include only id, name, and active; contact fields are restricted to ADMIN/MANAGER in the secured release. Supplier patch accepts editable fields and required version.

The implemented development supplier APIs are POST /suppliers, GET /suppliers and PATCH /suppliers/{supplierId}. They currently accept unauthenticated calls while security is deferred, and expose contact details. Supplier success responses use ApiResponse with status, message and data. POST returns 201. Listing and PATCH return 200. Names need not be unique. List search matches name ignoring case, with sort=name or createdAt and a UUID tie-breaker.

PATCH preserves omitted fields. Explicit null clears contactName, email or phone. Supplied name must be nonblank, supplied active must be a boolean, and version must be a nonnegative integer. Invalid or unknown fields return 400. A stale or concurrently changed version returns 409 VERSION_CONFLICT. Unknown and other-store supplier IDs return 404. Changes increment the version and refresh updatedAt. Deactivation retains the supplier row.

## Receipt payload and response

The receiving routes are implemented for local unauthenticated development. GET /receipts/context returns timezone, businessDate and actorLabel. POST /receipts requires Idempotency-Key and returns ApiResponse with HTTP/status 201 and message="Stock received successfully.". GET /receipts/{receiptId}, GET /batches, GET /batches/{batchId} and GET /batches/{batchId}/movements return wrapped 200 responses.

The receipt records a disabled local-development actor until session authentication is restored. Actor labels are explicit. Receipt availableQuantity describes initial receipt quantity; use batch detail for current balance. Batch listing supports productId, status, includeEmpty, page and size, ordered by expiresOn, receivedOn and UUID. Block/unblock and paginated status reviews are implemented. Eligibility/date query filters remain a later enhancement.

Key scope is store, actor, operation and key. Keys accept 1 to 128 letters, digits, dots, underscores, colons and hyphens. Batch code is trimmed, unit cost is normalized to two decimals, and the typed payload is hashed before retry comparison. Replays retain the original response and Location and set Idempotency-Replayed=true, including when the batch has since expired or the supplier is inactive. Known failed operations can be corrected and submitted as a new intent. Unknown network outcomes must retry the same key and payload.

```json
{
  "productId":"00000000-0000-4000-8000-000000000010",
  "supplierId":"00000000-0000-4000-8000-000000000003",
  "batchCode": "MILK-A",
  "quantity": 40,
  "unitCost": "22.00",
  "receivedOn": "2026-12-03",
  "expiresOn": "2026-12-05"
}
```

The dates are illustrative. Receiving integration fixtures inject 4 December 2026 at 19:30 UTC, which is 5 December in Asia/Kolkata. Read /receipts/context for a real request's business date. Response adds receiptId, batchId, availableQuantity, createdAt, createdBy and actorLabel. Batch detail exposes product identity, receipt identity, dates, quantities, unit cost, status, eligibility and version. Cost restrictions by CLERK role are planned for the secured release; current development responses include costs.

## Sale payload and allocation

Implemented with ApiResponse envelopes: POST returns HTTP/status 201, message="Sale recorded successfully.", Location and Idempotency-Replayed=false. GET detail/history/availability return HTTP/status 200 with descriptive messages and data. The response example below is the object inside data. UUIDs remain API fields but are hidden in React detail screens.

POST requires Idempotency-Key using the receipt header format. Scope is store, actor, RECORD_SALE and key. Matching key/payload replays the original 201 response before checking current price, activity or expiry; mismatched payload returns 409 IDEMPOTENCY_CONFLICT. Unknown fields (including client price) and noninteger/invalid quantities return 400. Inactive products return 409 PRODUCT_INACTIVE. Insufficient stock returns 409 INSUFFICIENT_STOCK with no partial writes. The server captures price and product name/SKU/unit and bounds total to 999999999999.99. No sale edit/delete routes exist.

GET /sales/availability?productId=UUID returns productId, productName, unit, unitPrice, saleableQuantity, businessDate, timezone and observedAt. It is not a reservation. Only ACTIVE positive batches expiring strictly after the store business date qualify; supplier activity does not invalidate existing stock. Allocation sorts by expiresOn, receivedOn and UUID. Product row locking serializes stock changes with receiving and reviews.

GET /sales accepts optional productId, from, to, page (default 0), size (default 20, capped 100). Both dates are inclusive store-local business dates; range is at most 366 days, calendar years 1..9999. Without to use today, without from use to minus 30 days. Invalid dates/pages return 400. Order is createdAt DESC then UUID DESC. History data has items/page/size/totalElements/totalPages. Items have captured sale fields and actor metadata; GET /sales/{saleId} additionally returns ordered allocations. Unknown/other-store detail and availability IDs return 404. History never exposes another store's sales.

```json
{"productId":"00000000-0000-4000-8000-000000000010","quantity":50}
```

```json
{
  "id":"00000000-0000-4000-8000-000000000081",
  "productId":"00000000-0000-4000-8000-000000000010",
  "productName":"Milk 500 ml",
  "sku":"MILK-500",
  "unit":"packet",
  "quantity": 50,
  "unitPrice": "30.00",
  "total": "1500.00",
  "allocations": [
    {"batchId":"00000000-0000-4000-8000-000000000021","batchCode":"MILK-A","quantity":40},
    {"batchId":"00000000-0000-4000-8000-000000000022","batchCode":"MILK-B","quantity":10}
  ],
  "createdAt":"2026-12-03T05:00:00Z",
  "createdBy":"00000000-0000-4000-8000-000000000001",
  "actorLabel":"Local development"
}
```

The client displays the server allocation as the confirmed result. Any preview is informational because other sales may occur before submission. Disable repeated submission while in flight and reuse the same key after an uncertain network result. On a known failed request the user can correct data and create a new submission intent/key.

## Waste, status, review, and settings writes

Waste implementation: POST /waste requires the same Idempotency-Key format as receiving/sales and body `{batchId,quantity,reason,note}`. Quantity is a JSON integer 1..1,000,000; reason is EXPIRED, DAMAGED, SPOILED or OTHER. Note is optional (max 500 characters), stripped and normalized to null when blank; OTHER requires a nonblank note. EXPIRED requires expiry on/before the current store business date. Other reasons can dispose of any positive physical balance, including blocked/expired batches or inactive products. Supplier activity does not restrict disposal.

POST returns ApiResponse with HTTP/status 201, Location `/api/v1/waste/{id}` and Idempotency-Replayed. Data fields are id, batchId, productId, productName, sku, unit, batchCode, quantity, reason, note, unitCost, totalCost, createdAt, createdBy and actorLabel. Product/batch facts and cost are server snapshots. Cost may be zero; total must fit NUMERIC(14,2). GET /waste/{id} returns wrapped 200 immutable detail. There are no waste edit/delete routes.

GET /waste supports productId, inclusive store-local from/to, page and size using the sales defaults/range/year validation and newest-first ordering. Page data is items/page/size/totalElements/totalPages, with full detail fields in each row. Other-store or unknown detail/batch IDs return 404. Current balance shortage returns 409 INSUFFICIENT_STOCK. Key scope is store/actor/RECORD_WASTE/key; canonical matching retries replay before current balance/date checks, mismatches return 409 IDEMPOTENCY_CONFLICT. No partial disposal or committed unfinished retry reservation is allowed.

Batch status PATCH and GET /batches/{id}/status-changes are implemented for current local development. PATCH validates ACTIVE/BLOCKED, reason (nonblank, <=500 characters) and nonnegative required version. It returns ApiResponse with status=200 and the updated BatchResponse. It changes neither quantities nor stock movements. Same status/current version is a no-op; stale version returns 409 VERSION_CONFLICT. Unblocking does not bypass expiry or product activity. Actual changes atomically update version/revision and save a trimmed reason with previousStatus/status in audit. Status history uses page/size, newest-first ordering and returns items/page/size/totalElements/totalPages under data. Unknown/other-store IDs return 404. No idempotency header is required: after network uncertainty, reread and review current state instead of blindly resubmitting an old version.

- Waste accepts batchId, quantity, reason, note. Response adds id, captured unitCost, totalCost, createdAt, and createdBy. It requires an idempotency key.
- Batch status accepts {"status":"BLOCKED","reason":"Packaging inspection","version":2}. Stale version returns 409 VERSION_CONFLICT. Product lock and version are both checked.
- Alert review accepts {"status":"RESOLVED","note":"Manager reviewed remaining stock","version":1}. It uses the current alert version for concurrent reviews. An identical resolved-state/note retry returns the current record. A stale version returns 409 VERSION_CONFLICT; a conflicting transition returns 409 INVALID_TRANSITION.
- Settings patch accepts {"nearExpiryDays":3,"version":1}. Timezone/currency/lookback are read-only during the first release to keep historical interpretation stable.

## Analysis, risk, and dashboard responses

The demand-analysis increment implements POST /analysis-runs with an empty JSON object, GET /analysis-runs/latest and GET /risk. V009 adds alert episodes and review endpoints; V010 adds daily scheduling and GET /dashboard. All current routes retain the explicitly deferred local security model. POST returns wrapped HTTP/status 201 with the run; there is no Idempotency-Key because each successful call creates a fresh immutable generation. A running call returns 409 ANALYSIS_RUNNING and an unexpected generation failure returns 500 ANALYSIS_FAILED. Failed attempts are recorded separately after rollback and never replace the last complete generation.

Run fields are runId, businessDate, status (COMPLETE/FAILED), startedAt, completedAt, inputRevision, batchCount, windowStart, windowEndExclusive, policyVersion and errorCode. GET /analysis-runs/latest returns ApiResponse data `{businessDate,timezone,currentRevision,analysisState,freshness,lastSuccessfulRun,lastAttempt}`. analysisState reflects the latest attempt (NOT_RUN/COMPLETE/FAILED); freshness describes the last complete generation (NOT_RUN/FRESH/STALE). Missing runs are null. A changed inventory revision or store business date makes the result stale, even if no stock changed at midnight.

GET /risk accepts optional productId and band (NONE/LOW/MEDIUM/HIGH/CRITICAL/UNAVAILABLE), page and size. Its wrapped data is `{metadata,items,page,size,totalElements,totalPages}`, where metadata has the same shape as GET latest. Filtering is applied to the latest successful generation before pagination. An empty page with NOT_RUN is distinct from a complete run with no positive stock.

Rows capture batchId, productId, productName, sku, unit, productActive, batchCode, batchStatus, receivedOn, expiresOn, quantity, daysRemaining, observedDays, salesUnits, averageDailyDemand, priorExpectedUnits, expectedUnits, surplusUnits, riskPercent, retailExposure, sellingPrice, band, confidence, eligibility, reason and observationStartDate. Decimal values are strings; unavailable estimates are null. Eligibility is ELIGIBLE/BLOCKED/DATE_INELIGIBLE/PRODUCT_INACTIVE. Confidence is LOW/BASELINE/INSUFFICIENT_HISTORY. Reason can explain unavailable history or excluded stock, or ZERO_RECENT_SALES for a complete zero-sales window. Detail uses these stored facts; current stock and price may differ.

POST /analysis-runs takes an empty JSON object and returns runId, businessDate, status, completedAt, inputRevision, and batchCount. The synchronous endpoint has a bounded timeout. A failed analysis returns 500 ANALYSIS_FAILED with correlation ID, and latest-run metadata explains the last successful generation remains available. Current lock contention returns 409 ANALYSIS_RUNNING.

Risk page metadata includes runId, generatedAt, freshness FRESH/STALE, observation window, policyVersion, and analysisState. A row contains batchId, productId, quantity, daysRemaining, observedDays, salesUnits, averageDailyDemand, expectedUnits, surplusUnits, riskPercent, retailExposure, band, confidence, and eligibility. Unavailable estimates are null, with a visible reason.

## Alert episodes and reviews (implemented V009)

Every successful POST /analysis-runs reconciles NEAR_EXPIRY (days remaining 1..near_expiry_days), DATE_INELIGIBLE (days remaining <=0), BLOCKED_STOCK (blocked batch) and SURPLUS (eligible batch with HIGH/CRITICAL risk). Only positive-stock batches enter analysis. Failed generations leave alerts and review history unchanged. Multiple conditions may apply to one batch, each with its own episode. An active condition has one episode; reanalysis updates its captured batch facts and last-seen time. Manual resolution stays resolved while the condition persists. A clearing run closes it, and recurrence starts the next episode number.

GET /alerts accepts optional `type`, `status`, `batchId`, `includeClosed=false`, `page=0`, `size=20` (1..100). Type and status are validated. The default returns active-condition episodes, including manually resolved ones. `includeClosed=true` includes cleared episodes. A batchId lookup includes all episodes for that batch. Results are newest opened first and wrapped under `data` as `{items,page,size,totalElements,totalPages}`. Each item has id, batchId, productName, sku, batchCode, expiresOn, quantity, riskBand, type, episode, status, conditionActive, openedAt, lastSeenAt, resolvedAt, resolutionNote and version.

PATCH /alerts/{id}/review accepts `{"status":"ACKNOWLEDGED","version":0}` or `{"status":"RESOLVED","note":"Moved to front display","version":1}`. Resolution requires a nonblank note of at most 500 characters. OPEN -> ACKNOWLEDGED/RESOLVED and ACKNOWLEDGED -> RESOLVED are valid while the condition is active. The same resolved status and note may be retried safely; other terminal transitions return 409 INVALID_TRANSITION. Stale version returns 409 VERSION_CONFLICT. Review changes neither stock nor revision. Unknown/other-store ID returns 404. GET /alerts/{id}/history returns newest-first immutable detection, manual action and clearing events with actor label, note, from/to status and reason code. Both endpoints use normal ApiResponse wrappers.

GET /dashboard is implemented and returns `{businessDate,timezone,activeProducts,saleableBatches,nearExpiryBatches,todaySalesValue,wasteCostValue,wasteDateFrom,wasteDateTo,unresolvedAlerts,retailExposure,exposureGeneratedAt,exposureFreshness,lastAnalysis}` under ApiResponse.data. Optional `from`/`to` select an inclusive waste-cost period, default previous 30 days through today, maximum 366 days and no future end date. Current counts use active products and currently saleable batches; near expiry uses the configured store threshold and excludes blocked, inactive, expired and empty batches. Today's sales use saved sale totals with store-local midnight boundaries. Waste cost uses captured disposal costs. Unresolved alerts are active-condition OPEN or ACKNOWLEDGED episodes. Exposure sums non-null estimates from one latest complete generation; without a successful generation or calculated exposure it is null. Missing analysis has NOT_RUN freshness. A different revision or business date marks previous exposure STALE. Cost and exposure remain separate money fields encoded as decimal strings.

The scheduled job checks at store-local 06:00 and uses the same analysis transaction, alert reconciliation and failure record as manual runs. V010 extends run triggerType to SCHEDULED. A complete run for the business date makes the scheduled attempt a no-op; a database unique index prevents two successful scheduled rows for that store/day. The current release does not catch up a missed 06:00 after restart. No scheduler-specific HTTP route is exposed.

## Error contract

```json
{
  "code":"INSUFFICIENT_STOCK",
  "message":"Only 25 eligible units are available.",
  "fieldErrors":[],
  "correlationId":"<generated correlation reference>"
}
```

- 400 VALIDATION_ERROR for malformed input, bad dates, unsupported enum, or unknown fields. fieldErrors entries have field and message.
- 401 AUTHENTICATION_REQUIRED or AUTHENTICATION_FAILED.
- 403 FORBIDDEN for a role denial or CSRF_INVALID for a missing/invalid token.
- 404 NOT_FOUND for an inaccessible or missing scoped resource.
- 409 DUPLICATE_SKU, DUPLICATE_BATCH, INSUFFICIENT_STOCK, PRODUCT_INACTIVE, SUPPLIER_INACTIVE, PRODUCT_IN_USE, SUPPLIER_IN_USE, UNIT_LOCKED, VERSION_CONFLICT, INVALID_TRANSITION, IDEMPOTENCY_CONFLICT, INVENTORY_BUSY, or ANALYSIS_RUNNING.
- 429 RATE_LIMITED for login throttling.
- 500 INTERNAL_ERROR or ANALYSIS_FAILED for unexpected failures. Display a safe message and correlation ID.
- 503 DATABASE_UNAVAILABLE when readiness has failed and a request cannot be served.

Never include SQL, a stack trace, session data, or secrets. Use centralized exception mapping and contract tests so frontend error handling follows the documented shape. Keep generated OpenAPI aligned with these examples during implementation.
