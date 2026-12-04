# REST API contract

## Current development state

The owner deferred Spring Security on 4 December 2026. The implemented product routes currently accept unauthenticated calls and use the oldest store (ordered by creation time, then UUID). Login, roles, session cookies and CSRF requirements below describe the planned secured release. The README documents the current Postman workflow.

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
| GET /suppliers | Search/paginate suppliers | All roles | 200 |
| POST /suppliers | Create supplier | ADMIN | 201 |
| PATCH /suppliers/{id} | Edit contact/active with version | ADMIN | 200 |
| POST /receipts | Receive one batch | ADMIN/MANAGER | 201 |
| GET /receipts/{id} | Read saved receipt | ADMIN/MANAGER | 200 |
| GET /batches | Filter inventory | All roles | 200 |
| GET /batches/{id} | Batch detail | All roles | 200 |
| PATCH /batches/{id}/status | Block/unblock with reason | ADMIN/MANAGER | 200 |
| GET /batches/{id}/movements | Append-only history | ADMIN/MANAGER | 200 |
| POST /sales | Single-product FEFO sale | All roles | 201 |
| GET /sales | Store sale history | All roles | 200 |
| GET /sales/{id} | Sale with allocations | All roles | 200 |
| POST /waste | Record actual disposal | ADMIN/MANAGER | 201 |
| GET /waste | Waste history | ADMIN/MANAGER | 200 |
| POST /analysis-runs | Run current analysis synchronously | ADMIN/MANAGER | 201 |
| GET /analysis-runs/latest | Latest run and freshness | ADMIN/MANAGER | 200 |
| GET /risk | Latest complete snapshot page | ADMIN/MANAGER | 200 |
| GET /alerts | Review queue | ADMIN/MANAGER | 200 |
| PATCH /alerts/{id}/review | Acknowledge/resolve | ADMIN/MANAGER | 200 |
| GET /dashboard | Defined operational metrics | ADMIN/MANAGER | 200 |
| GET /audit | Paginated audit events | ADMIN/MANAGER | 200 |
| GET /settings | Store time and thresholds | ADMIN/MANAGER | 200 |
| PATCH /settings | Update near-expiry threshold with version | ADMIN | 200 |

Only GET requests are safe to prefetch. Creation responses include a Location header for their resource where a detail route exists. Analysis creation returns its result inline. Idempotent replays return the original status and response plus Idempotency-Replayed: true. Analysis runs use a store execution lock and a fresh generation per successful request. They do not require the write-operation idempotency key.

## Listing and filtering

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

```json
{
  "sku": "MILK-500",
  "name": "Milk 500 ml",
  "unit": "packet",
  "sellingPrice": "30.00"
}
```

Product response adds id, active, observationStartDate, version, createdAt, and updatedAt. PATCH accepts name, sellingPrice, active, and required version. Unknown or immutable fields return 400. Supplier creation accepts name and optional contactName, email, and phone. Supplier response adds id, active, version, and timestamps. CLERK list responses include only id, name, and active; contact fields are restricted to ADMIN/MANAGER in the secured release. Supplier patch accepts editable fields and required version.

The implemented development supplier APIs are POST /suppliers, GET /suppliers and PATCH /suppliers/{supplierId}. They currently accept unauthenticated calls while security is deferred, and expose contact details. Supplier success responses use ApiResponse with status, message and data. POST returns 201. Listing and PATCH return 200. Names need not be unique. List search matches name ignoring case, with sort=name or createdAt and a UUID tie-breaker.

PATCH preserves omitted fields. Explicit null clears contactName, email or phone. Supplied name must be nonblank, supplied active must be a boolean, and version must be a nonnegative integer. Invalid or unknown fields return 400. A stale or concurrently changed version returns 409 VERSION_CONFLICT. Unknown and other-store supplier IDs return 404. Changes increment the version and refresh updatedAt. Deactivation retains the supplier row.

## Receipt payload and response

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

The dates are illustrative. Test fixtures use an injected 3 December store date. A real request must satisfy current-date rules. Response adds receiptId, batchId, availableQuantity, createdAt, and createdBy. Batch detail exposes product identity, receipt identity, dates, quantities, unit cost, status, eligibility, and version. Cost fields in batch DTOs are omitted for CLERK responses.

## Sale payload and allocation

```json
{"productId":"00000000-0000-4000-8000-000000000010","quantity":50}
```

```json
{
  "id":"00000000-0000-4000-8000-000000000081",
  "productId":"00000000-0000-4000-8000-000000000010",
  "quantity": 50,
  "unitPrice": "30.00",
  "total": "1500.00",
  "allocations": [
    {"batchId":"00000000-0000-4000-8000-000000000021","batchCode":"MILK-A","quantity":40},
    {"batchId":"00000000-0000-4000-8000-000000000022","batchCode":"MILK-B","quantity":10}
  ],
  "createdAt":"2026-12-03T05:00:00Z"
}
```

The client displays the server allocation as the confirmed result. Any preview is informational because other sales may occur before submission. Disable repeated submission while in flight and reuse the same key after an uncertain network result. On a known failed request the user can correct data and create a new submission intent/key.

## Waste, status, review, and settings writes

- Waste accepts batchId, quantity, reason, note. Response adds id, captured unitCost, totalCost, createdAt, and createdBy. It requires an idempotency key.
- Batch status accepts {"status":"BLOCKED","reason":"Packaging inspection","version":2}. Stale version returns 409 VERSION_CONFLICT. Product lock and version are both checked.
- Alert review accepts {"status":"RESOLVED","note":"Manager reviewed remaining stock","version":1}. Add a version field to alert storage for concurrent reviews. An identical terminal-state retry returns the current record. A conflicting state transition returns 409 INVALID_TRANSITION.
- Settings patch accepts {"nearExpiryDays":3,"version":1}. Timezone/currency/lookback are read-only during the first release to keep historical interpretation stable.

## Analysis, risk, and dashboard responses

POST /analysis-runs takes an empty JSON object and returns runId, businessDate, status, completedAt, inputRevision, and batchCount. The synchronous endpoint has a bounded timeout. A failed analysis returns 500 ANALYSIS_FAILED with correlation ID, and latest-run metadata explains the last successful generation remains available. Current lock contention returns 409 ANALYSIS_RUNNING.

Risk page metadata includes runId, generatedAt, freshness FRESH/STALE, observation window, policyVersion, and analysisState. A row contains batchId, productId, quantity, daysRemaining, observedDays, salesUnits, averageDailyDemand, expectedUnits, surplusUnits, riskPercent, retailExposure, band, confidence, and eligibility. Unavailable estimates are null, with a visible reason.

Dashboard response contains businessDate, timezone, activeProducts, saleableBatches, nearExpiryBatches, todaySalesValue, wasteCostValue, wasteDateFrom, wasteDateTo, unresolvedAlerts, retailExposure, exposureGeneratedAt, exposureFreshness, and lastAnalysis. Values have the meanings in FRD. Cost and exposure are separate money fields. Missing analysis gives null exposure and NOT_RUN freshness.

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
- 409 DUPLICATE_SKU, DUPLICATE_BATCH, INSUFFICIENT_STOCK, PRODUCT_INACTIVE, VERSION_CONFLICT, INVALID_TRANSITION, IDEMPOTENCY_CONFLICT, INVENTORY_BUSY, or ANALYSIS_RUNNING.
- 429 RATE_LIMITED for login throttling.
- 500 INTERNAL_ERROR or ANALYSIS_FAILED for unexpected failures. Display a safe message and correlation ID.
- 503 DATABASE_UNAVAILABLE when readiness has failed and a request cannot be served.

Never include SQL, a stack trace, session data, or secrets. Use centralized exception mapping and contract tests so frontend error handling follows the documented shape. Keep generated OpenAPI aligned with these examples during implementation.
