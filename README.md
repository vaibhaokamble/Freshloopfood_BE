# FreshLoop backend

## Dashboard and daily analysis

Restart the backend to apply Flyway V010, then open **Dashboard**. `GET http://localhost:8080/api/v1/dashboard` with No Auth returns wrapped current-store metrics. Active products and saleable/near-expiry batch counts describe live state. `todaySalesValue` sums saved sale totals for the current store-local day. `wasteCostValue` sums captured disposal costs for the default previous 30 days through today. `retailExposure` comes only from the latest complete analysis; it is null when no eligible batch has a calculated estimate. `exposureFreshness` and `lastAnalysis` explain absent, stale and failed-analysis states.

Postman: call `GET /api/v1/dashboard?from=2026-12-01&to=2026-12-05`, replacing both dates with the desired inclusive waste period. The range can cover at most 366 days and cannot end after the store business date. The response includes `wasteDateFrom` and `wasteDateTo` so the displayed total is traceable. Dashboard actions link to the relevant catalog, inventory, sales, waste and risk screens. Recorded waste **cost** is separate from estimated retail **exposure**.

`DailyAnalysisScheduler` checks the store's timezone at 06:00 local time and calls the same coordinator as manual analysis. A successful analysis already recorded for that business date is skipped. V010 allows `SCHEDULED` trigger rows and enforces one successful scheduled row per store/day. The scheduler does not backfill a missed 06:00 after restart; the dashboard shows the missing or stale analysis and **Risk Review → Run analysis** remains available. Run exclusivity is local to one application instance, while the store row lock and database index protect publication across instances.

## Alert episodes and manager review

Restart the backend to apply V009, then open **Risk Review → Alert queue**. Each successful analysis reconciles four conditions against the latest batch snapshots: NEAR_EXPIRY when a positive-stock batch expires in 1 through the configured number of store days, DATE_INELIGIBLE when expiry has been reached, BLOCKED_STOCK when the batch is blocked, and SURPLUS when an eligible batch has HIGH or CRITICAL forecast risk. The near-expiry cutoff comes from the store's current `near_expiry_days` setting (default 3). Analysis failure leaves the previous alert queue unchanged.

Postman sequence with No Auth and base `http://localhost:8080/api/v1`:

1. `POST /analysis-runs` with JSON `{}`. Expect **201 Created**. This publishes risk snapshots and alert changes together.
2. `GET /alerts?status=OPEN&page=0&size=20`. Expect HTTP 200 with `{status,message,data}`; `data` contains `items,page,size,totalElements,totalPages`. The default queue shows episodes whose conditions are still active. Filter with `type=NEAR_EXPIRY`, `status=ACKNOWLEDGED`, or `includeClosed=true`. A `batchId` filter shows that batch's episodes, including cleared ones.
3. Copy `data.items[0].id` and `version`. `PATCH /alerts/{alertId}/review` with `{"status":"ACKNOWLEDGED","version":0}` returns HTTP 200 and the updated alert. Then send `{"status":"RESOLVED","note":"Moved stock to the front display","version":1}` using its current version. A resolution note is required, at most 500 characters.
4. `GET /alerts/{alertId}/history?page=0&size=20` shows newest-first detection, acknowledgment, manual resolution, and condition-cleared events. The disabled local-development actor identifies manual reviews; system events have actor `System`.

Reviewing never changes quantity, price, or inventory revision. An old version returns 409 VERSION_CONFLICT. An invalid state transition returns 409 INVALID_TRANSITION. Retrying the identical resolved state/note returns the current record. A manually resolved episode stays resolved while its condition persists; after a successful analysis observes clearing, a later recurrence opens a new numbered episode. UUIDs remain in the API for linking but are hidden in the UI. Daily scheduling and the dashboard are described above.

Trace `AlertController → ReviewAlertRequest → AlertReviewService → derived repositories`; generation calls `AlertConditionService` inside the same transaction as V008 snapshots. V009 stores UUID keyed episodes and immutable review events, with one active episode per store/batch/type.

## Demand analysis and Risk Review

Restart the backend to apply V008, then open **Risk Review**. Run analysis manually to capture current positive physical stock and demand over the last seven complete store-local days. Today's sales, receiving and waste do not enter historical demand. Observation starts at the first receipt; zero-sale days count. No complete observation days means unavailable estimates, while fewer than seven gives low confidence.

Postman uses base `http://localhost:8080/api/v1`:

1. `GET /analysis-runs/latest` distinguishes never-run, successful and failed latest attempts, and reports freshness of the last successful run.
2. `POST /analysis-runs` with `Content-Type: application/json` and body `{}` returns **201 Created** with a new immutable run. No idempotency key is required. Concurrent execution returns 409 ANALYSIS_RUNNING.
3. `GET /risk?band=MEDIUM&page=0&size=20` reads the latest successful snapshots. Optional productId and band filters are applied before pagination. Size must be 1..100. Results and metadata appear under ApiResponse.data.
4. Inspect captured sales, observation days, daily demand, expiry, prior expected FEFO allocations, surplus and estimated retail exposure. With demand 12/day, batches 40 expiring in two days and 60 in five days receive expected allocations 24 and 36; their surplus is 16 and 24. At price 30.00, total estimated retail exposure is 1200.00.
5. After a stock/price change or store midnight, refresh metadata: the old generation is STALE. Run again for current inputs. A failed run preserves prior complete rows and records the failed attempt separately.

Forecasting never changes stock or movements and never makes blocked, expired or inactive-product stock saleable. Such stock remains visible with unavailable estimates. This baseline does not correct for stockouts or promotions. Exposure uses captured selling price and is distinct from Waste's actual cost. Alert review, scheduling and dashboard are described above.

Trace the analysis controller, generation/read services, DemandForecast calculator and derived repositories under `com.freshloop.analysis`, then React `src/features/risk`. The single-instance execution lock and actor -> store publication locks protect runs and input consistency without handwritten repository queries. Multi-instance coordination remains future work. See [analysis plan](FreshLoop_Documents/16_RISK_ANALYSIS_IMPLEMENTATION_PLAN.md) and [verification record](FreshLoop_Documents/11_VERIFICATION_RECORD.md).

## Waste: record actual disposal

Restart the backend to apply V007, then open **Waste**. Choose a product and a batch with physical stock, enter the disposed quantity and reason, review the cost basis and confirm that disposal actually happened. Expired, blocked and inactive-product stock can be disposed of. EXPIRED requires the batch's expiry date to have been reached in the store timezone; OTHER requires a note. Historical waste events cannot be edited or deleted.

Postman sequence (base `http://localhost:8080/api/v1`):

1. Read `/batches?includeEmpty=false` and copy a batch UUID with positive physical stock.
2. Send `POST /waste` with `Content-Type: application/json` and `Idempotency-Key: postman-waste-001`:

   ```json
   {"batchId":"<batch UUID>","quantity":2,"reason":"DAMAGED","note":"Packaging damaged during handling"}
   ```

3. Expect **201 Created**, `Location: /api/v1/waste/<waste UUID>` and `{status:201,message,data}`. `data` contains captured product/batch facts, quantity/reason/note, `unitCost`, `totalCost`, timestamp and actor. Two units at batch cost 22.00 produce totalCost `44.00` and reduce five physical units to three.
4. Retry the same key/body after an uncertain response: the original 201 returns with `Idempotency-Replayed: true` and no additional deduction. Use a new key only for a new disposal. A changed body with a completed key returns 409 IDEMPOTENCY_CONFLICT.
5. Read `/waste/<waste UUID>` and `/waste?productId=<product UUID>&from=2026-12-04&to=2026-12-04&page=0&size=20`. Replace illustrative dates with the store business date. Dates are inclusive, at most 366 days; default range is the previous 30 days through today. Page size is capped at 100. Inventory history shows **Stock disposed** with a negative quantity.

Trace `WasteController -> CreateWasteRequest -> WasteService -> derived repositories`. Server cost snapshots use exact decimals, including zero-cost stock. Physical balance, waste event, movement, audit, revision and saved retry response commit together under the existing lock order. A quantity exceeding current physical stock returns 409 INSUFFICIENT_STOCK without partial changes. Pending retries stay in React memory; recover them before leaving or forcing a reload. See [the waste plan](FreshLoop_Documents/15_WASTE_IMPLEMENTATION_PLAN.md) for scope and [verification](FreshLoop_Documents/11_VERIFICATION_RECORD.md) for executed results.

## Sales: record, inspect and retry

Sales is implemented end to end. Restart the backend to apply Flyway V006, then open **Sales** in React. Choose an active product, enter whole units, review and confirm. The server captures the current price and product name/SKU/unit, then deducts ACTIVE positive batches whose expiry is strictly after the store business date. Allocation order is expiry, received date, then UUID. Confirmed sales are immutable; there are no edit/delete routes.

Postman walkthrough (base URL `http://localhost:8080/api/v1`):

1. Create a product and supplier, then receive stock using the receiving walkthrough below. Copy the product UUID from `data.id`.
2. Send `GET /sales/availability?productId=<product UUID>`. `data.saleableQuantity` is informational and does not reserve stock.
3. Send `POST /sales` with `Content-Type: application/json` and `Idempotency-Key: postman-sale-001`:

   ```json
   {"productId":"<product UUID>","quantity":50}
   ```

4. Expect **201 Created**, `Location: /api/v1/sales/<sale UUID>` and `{ "status": 201, "message": "Sale recorded successfully.", "data": ... }`. Data contains captured product fields, quantity, `unitPrice`, `total`, ordered batch allocations, timestamp and actor label. With price 30.00 and eligible batches of 40 and 35, selling 50 returns total `1500.00` and allocations 40 + 10.
5. Repeat the identical body and key: the original response returns with `Idempotency-Replayed: true`, without another deduction. Use a new key for a new sale. After a lost response, preserve the original key/body until recovered; changing the body for a committed key returns 409 `IDEMPOTENCY_CONFLICT`.
6. Send `GET /sales/<sale UUID>` and `GET /sales?productId=<product UUID>&from=2026-12-04&to=2026-12-04&page=0&size=20`. Replace illustrative dates with the store business date from `/receipts/context`. Dates are inclusive in the store timezone, range at most 366 days, size capped at 100, newest first. Without dates the range is the previous 30 days through today.
7. Open Inventory with **Include empty batches** when necessary. Stock history shows negative **Stock sold** movements alongside positive receipts. Insufficient eligible stock returns 409 `INSUFFICIENT_STOCK` without partial deductions.

Trace `SaleController -> CreateSaleRequest -> SaleService -> derived repositories`. The actor -> product -> store lock order coordinates sales with receiving and batch reviews. Sale, allocations, deductions, movements, audit, inventory revision and saved retry response commit together. Price/availability previews can change before confirmation; the saved response is authoritative. Quantities are 1..1,000,000, and total must fit NUMERIC(14,2).

Verification: all **40 backend tests passed**, including 13 sales tests; the frontend production build and connected browser checks passed. Run `.\mvnw.cmd -Dtest=SaleControllerIntegrationTest test` with a dedicated test database, or `.\mvnw.cmd clean verify` for the full suite. See [sales implementation plan](FreshLoop_Documents/14_SALES_IMPLEMENTATION_PLAN.md) and [verification record](FreshLoop_Documents/11_VERIFICATION_RECORD.md). Session authentication and role checks are enabled; changes remain uncommitted.

## Inventory inspection and batch availability

Inventory lists physical stock separately from sale eligibility. GET `/api/v1/batches?productId=<UUID>&status=BLOCKED&includeEmpty=true&page=0&size=20` supports optional productId and status (ACTIVE/BLOCKED), plus includeEmpty, page and size. Omit status to include both review states. Positive physical quantities are shown by default, including expired or blocked stock. Ordering is expiry date, received date and UUID. Eligibility labels are computed from product activity, review status, expiry and quantity; eligibility/date query filters remain a later enhancement.

1. GET `/api/v1/batches/{batchId}` and read the current data.version.
2. PATCH `/api/v1/batches/{batchId}/status` with No Auth, Content-Type application/json and a required review reason:

```json
{"status":"BLOCKED","reason":"Packaging needs inspection","version":0}
```

Expect HTTP/status 200 and the updated batch under data. To unblock, read its latest version, send status="ACTIVE" and a new review reason. Reason is nonblank and at most 500 characters. Status changes preserve availableQuantity, receivedQuantity and all stock movements. An expired batch remains DATE_INELIGIBLE after unblocking; an inactive product remains ineligible. Same status with the current version is a no-op without a duplicate audit or revision increment. Stale versions return 409 VERSION_CONFLICT. After an uncertain response, reread the batch and review history before submitting again.

3. GET `/api/v1/batches/{batchId}/status-changes?page=0&size=20` for newest-first status reviews, including previousStatus, status, reason, actorLabel and createdAt.
4. GET `/api/v1/batches/{batchId}/movements` for the separate quantity ledger.

Follow InventoryController -> UpdateBatchStatusRequest -> BatchStatusService. It locks the development actor, reads a batch reference projection, locks the product, then loads current batch state and checks version. Status/version, audit and inventory revision commit together; audit failure rolls them all back. No stock movement is inserted for a status review. The actor -> product -> store lock order matches receiving. Read paths use InventoryService and Spring Data derived repositories.

Restart the updated backend so Flyway applies V005, the status-review history index. In React, sign in, open Inventory, choose filters, open a batch, select Block batch or Unblock batch, enter a reason and review the confirmation. Status reviews appear separately from stock history. UUIDs stay internal to the UI, and the actor label comes from the authenticated session or configured local development actor.

Run `.\mvnw.cmd -Dtest=InventoryControllerIntegrationTest test` against a dedicated test database, or run the full suite using the setup below. See [the inventory plan](FreshLoop_Documents/13_INVENTORY_CONTROL_PLAN.md) and [verification record](FreshLoop_Documents/11_VERIFICATION_RECORD.md).

## Product and supplier CRUD

The catalog supports create, read, partial update and deletion of unused records. UUIDs identify every resource. Responses use ApiResponse with status, message and data. Spring Security protects the routes and applies the configured role rules.

| Operation | Products | Suppliers | Success |
| --- | --- | --- | --- |
| Create | POST /api/v1/products | POST /api/v1/suppliers | 201 and Location |
| List/search | GET /api/v1/products | GET /api/v1/suppliers | 200, page under data |
| Read one | GET /api/v1/products/{productId} | GET /api/v1/suppliers/{supplierId} | 200, saved record |
| Update supplied fields | PATCH /api/v1/products/{productId} | PATCH /api/v1/suppliers/{supplierId} | 200, updated record |
| Delete unused record | DELETE /api/v1/products/{productId}?version=N | DELETE /api/v1/suppliers/{supplierId}?version=N | 200, message and data=null |

Read the record first and use its current data.version. For example, PATCH a product with Content-Type application/json and this body, replacing version with the actual value:

```json
{"name":"Milk 500 ml","sellingPrice":"35.00","active":true,"version":0}
```

Omitted fields remain unchanged. SKU cannot change. Unit can change only before the first stock receipt. Explicit null cannot clear required product fields. Identical/version-only updates do not increment product version. Actual changes increment store inventory revision for future analysis freshness. A stale version returns 409 VERSION_CONFLICT; reread and review the latest record before changing it.

Delete permanently removes an unused catalog entry. Missing/negative version returns 400; missing or other-store IDs return 404. Stock history blocks deletion with 409 PRODUCT_IN_USE or SUPPLIER_IN_USE. Use PATCH with active=false and the latest version instead. Deactivation preserves receipts, batches and ledger. React offers these operations from each catalog detail drawer, with explicit delete confirmation and an edit/deactivate option when history blocks deletion.

Follow ProductController -> UpdateProductRequest -> ProductService -> ProductRepository. Supplied field names distinguish omission from null. The product row lock coordinates edits/deletion with receiving; the supplier deletion lock coordinates with receiving's read lock. Version checks reject outdated screens and PostgreSQL foreign keys protect history. All repositories use derived methods.

With a dedicated test database selected, run `.\mvnw.cmd -Dtest=CatalogMaintenanceIntegrationTest test`. See [the implementation plan](FreshLoop_Documents/12_CATALOG_MAINTENANCE_PLAN.md) and [verification record](FreshLoop_Documents/11_VERIFICATION_RECORD.md) for coverage and results.

## Receive Stock module

Receive Stock saves a delivery as one receipt, one batch, one positive stock movement, one audit event and one completed idempotency record. These writes, the product's first observation date and the store inventory revision commit together.

Security is deferred. Migration V004 creates a disabled local-development account for each existing store. Receiving records its UUID and displays Local development as the actor. It has a disabled password and cannot be used for login. Authenticated actor resolution will replace this choice in the Spring Security feature.

1. GET `/api/v1/receipts/context` to read the store timezone and business date.
2. POST `/api/v1/receipts` with Content-Type application/json and an Idempotency-Key header. Generate one UUID for the submission and keep it when retrying.

```json
{
  "productId": "<saved product UUID>",
  "supplierId": "<saved supplier UUID>",
  "batchCode": "MILK-A",
  "quantity": 40,
  "unitCost": "22.00",
  "receivedOn": "<store business date, YYYY-MM-DD>",
  "expiresOn": "<a date after the store business date>"
}
```

The product and supplier must be active. Quantity is a JSON whole number from 1 through 1,000,000. Unit cost is a quoted nonnegative decimal with at most two decimal places. Received date cannot be in the future, and expiry must be after both the received date and the current store date. Batch code is unique for that product in the store.

Expect HTTP 201 with receiptId, batchId, quantities, dates and actor information under data. Location points to GET /api/v1/receipts/{receiptId}. Replaying the same normalized payload and key returns the original 201 response with Idempotency-Replayed=true. A changed payload with the same key returns 409 IDEMPOTENCY_CONFLICT. A duplicate batch under a new key returns 409 DUPLICATE_BATCH.

3. GET `/api/v1/batches?productId=<UUID>&page=0&size=20` to inspect physical stock in expiry/received-date/UUID order. Add includeEmpty=true to include exhausted batches.
4. GET `/api/v1/batches/{batchId}` to inspect a batch and its current eligibility.
5. GET `/api/v1/batches/{batchId}/movements` to inspect its append-only movement history.

The receiving transaction first locks the development actor row so simultaneous retry checks for that actor cannot both create a receipt. It then locks the product for stock operations and reads the supplier with a shared lock. The store row is locked last to increment its revision without losing a concurrent increment. All repositories use Spring Data derived methods.

Follow ReceiptController -> ReceivingService -> repositories -> PostgreSQL. Read the createReceiptRequest validation, then trace the actor/key check, product lock, date rules, receipt/batch insert, movement and audit writes, and final response storage. The React confirmation uses the same payload and key after an uncertain network outcome.

Restart the backend with the updated code and your development database selected so Flyway applies V004. Keep test runs on a separate disposable/test database. With its environment variables selected, run `.\mvnw.cmd -Dtest=ReceivingControllerIntegrationTest test` for the receiving checks or `.\mvnw.cmd clean verify` for the complete backend suite. Open Receive stock in React after the backend health endpoint returns UP. Use an existing active product and supplier; do not reuse a batch code for the same product.

The immutable receipt response's availableQuantity is its initial received quantity, preserved for retries. Read batch detail for the current physical balance and eligibility. Receipt and sale ledger reconciliation and restart/retry/concurrency/rollback tests have been verified; waste deductions are a later feature. See [the verification record](FreshLoop_Documents/11_VERIFICATION_RECORD.md) for the executed checks and remaining limits.

## Direct Postman calls

Successful product responses use `ApiResponse<T>`. Its status matches the HTTP status, message describes the outcome, and data contains the product DTO or page DTO.

```json
{
  "status": 201,
  "message": "Product created successfully.",
  "data": {
    "id": "7b605045-6790-4b4b-9b83-77aacd2b7891",
    "sku": "MILK-500",
    "name": "Milk 500 ml",
    "unit": "packet",
    "sellingPrice": "30.00",
    "active": true,
    "observationStartDate": null,
    "version": 0,
    "createdAt": "2026-12-04T06:00:00Z",
    "updatedAt": "2026-12-04T06:00:00Z"
  }
}
```

The ID and timestamps above are illustrative. Use data.id or the Location header from your actual response when retrieving the saved product. GET responses use status 200. Error responses retain code, message, fieldErrors and correlationId.

UUIDs are generated for all current table identifiers. Migration V003 preserves existing records and their relationships while assigning new UUIDs. Existing numeric URLs must be replaced with IDs from the product listing. Spring Data derives repository queries from method names.

Start the backend normally, obtain a session through the sign-in flow, and include that authenticated session when calling protected endpoints from Postman.

1. POST `http://localhost:8080/api/v1/products` with Content-Type application/json and body `{"sku":"MILK-500","name":"Milk 500 ml","unit":"packet","sellingPrice":"30.00"}`. Expect 201 and a Location header.
2. GET the returned Location, such as `http://localhost:8080/api/v1/products/7b605045-6790-4b4b-9b83-77aacd2b7891`, to retrieve the saved product.
3. GET `http://localhost:8080/api/v1/products?q=milk&page=0&size=20&sort=name` to search.

The server selects the oldest store (ordered by creation time, then UUID). Flyway creates an initial store if none exists. Requests require no login cookies or CSRF headers. Keep this unauthenticated development backend local. Session login, roles and CSRF protection return in the later Spring Security feature.

FreshLoop helps one food store receive stock by batch, sell the earliest-expiring eligible units first, review likely surplus, and record actual waste. This Spring Boot backend uses PostgreSQL. The React client lives in a separate repository.

## Run the backend locally

Use JDK 21 and PostgreSQL 17. From a PostgreSQL administrator's psql session, create a local application role and two empty databases once. The password command prompts privately.

```sql
CREATE ROLE freshloop LOGIN;
\password freshloop
CREATE DATABASE freshloop OWNER freshloop;
CREATE DATABASE freshloop_test OWNER freshloop;
```

Open PowerShell in the backend repository. On this workstation the PostgreSQL tools live under `D:\Installation\Postgres\bin`. Set the password for this terminal session and run the tests against the dedicated test database.

```powershell
$env:FRESHLOOP_DB_USER = 'freshloop'
$env:FRESHLOOP_DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Database password' -AsSecureString)).Password
$env:FRESHLOOP_DB_URL = 'jdbc:postgresql://localhost:5432/freshloop_test'
.\mvnw.cmd clean verify
```

Switch to the development database and start the application. Flyway applies pending migrations, then Hibernate checks the entity mappings.

```powershell
$env:FRESHLOOP_DB_URL = 'jdbc:postgresql://localhost:5432/freshloop'
.\mvnw.cmd spring-boot:run
```

From a second terminal run `curl.exe http://localhost:8080/actuator/health`. Stop the server with Ctrl+C.

## Backend package and naming conventions

Group Java code by business feature under `com.freshloop`. Within each feature, group classes by responsibility as they are introduced. For example, `catalog.entity.Product` maps a database row and `catalog.repository.ProductRepository` handles persistence. Mirror the production package in the test tree and name integration tests for the component they exercise, such as `ProductRepositoryIntegrationTest`.

Use full domain names in Java, such as `stockKeepingUnit`, and descriptive variable names, such as `persistedProduct`. Keep database and API field names aligned with their published contracts.

## Learn the catalog persistence checkpoint

1. Read [V001](src/main/resources/db/migration/V001__catalog_foundation.sql). A product belongs to a store. PostgreSQL gives each product an ID and enforces one uppercase SKU per store.
2. Read [Product](src/main/java/com/freshloop/catalog/entity/Product.java). Lombok generates the getters, setters and no-argument constructor. The service normalizes the SKU and converts the INR price to an exact decimal before saving.
3. Read [ProductRepository](src/main/java/com/freshloop/catalog/repository/ProductRepository.java). Spring Data implements the save operation and the lookup by store and product ID.
4. Follow [ProductRepositoryIntegrationTest](src/test/java/com/freshloop/catalog/repository/ProductRepositoryIntegrationTest.java). It saves milk at INR 30.00, closes Spring Boot and its connection pool, starts a fresh application context, then looks up the committed row. It also exercises a different store ID and a duplicate SKU.
5. Repeat only this checkpoint with the test database selected by running `.\mvnw.cmd -Dtest=ProductRepositoryIntegrationTest test`. Trace which fields Java sets and which values PostgreSQL supplies at insertion.

## Learn the product API checkpoint

1. Follow `POST /api/v1/products` in [ProductController](src/main/java/com/freshloop/catalog/controller/ProductController.java). The request body contains `{"sku":"milk-500","name":"Milk 500 ml","unit":"packet","sellingPrice":"30.00"}`. Spring validates the fields before the controller calls the service.
2. Follow [ProductService](src/main/java/com/freshloop/catalog/service/ProductService.java). It selects the oldest store (ordered by creation time, then UUID) and saves the product in a transaction. The response includes a string ID and a Location header.
3. Follow `GET /api/v1/products/{productId}` after restarting the application. The API retrieves products belonging to the selected store. An unknown ID or a product in another store returns 404.
4. With the test database selected, run `.\mvnw.cmd -Dtest=ProductControllerIntegrationTest test`. The [controller integration test](src/test/java/com/freshloop/catalog/controller/ProductControllerIntegrationTest.java) exercises direct HTTP requests and verifies stored data in PostgreSQL. Try tracing the two paths for a zero price (400) and a duplicate SKU (409).

## Learn product listing and search

Call `GET /api/v1/products?q=milk&active=true&page=0&size=20&sort=name` directly from Postman with No Auth.

1. The controller reads the query parameters. Search text matches the product name or SKU, ignoring case. An omitted active filter includes both active and inactive products.
2. The service selects the single development store, validates the pagination and sort, and caps page size at 100. Sort accepts name, sku or createdAt in ascending order, with the ID as a stable tie-breaker.
3. The repository queries only that store. Search characters such as percent are literal text. PostgreSQL retrieves the requested page and counts matching rows.
4. The response data contains items, page, size, totalElements and totalPages. The frontend can use these values to display results and enable the next-page control.
5. Run `.\mvnw.cmd -Dtest=ProductControllerIntegrationTest test` with the test database selected. Its listing checks cover case-insensitive search, active filters, store isolation, pages, empty results, size limits and invalid input.

## Supplier API walkthrough

Suppliers identify who delivers stock. Their names can repeat, and each supplier receives its own UUID. The backend uses the same development store as the product module.

1. POST `http://localhost:8080/api/v1/suppliers` with No Auth, Content-Type application/json, and the following body.

```json
{
  "name": "Sunrise Dairy",
  "contactName": "Anita",
  "email": "anita@example.com",
  "phone": "+91 90000 00000"
}
```

Expect HTTP 201 and an ApiResponse with message="Supplier created successfully.". The data includes id, contact fields, active=true, version=0 and timestamps. Only name is required.

2. GET `http://localhost:8080/api/v1/suppliers?q=dairy&page=0&size=20&sort=name`. Expect HTTP 200, matching names and pagination under data. Search ignores case. Sort supports name or createdAt, followed by UUID for stable ordering. Page size is capped at 100. Inactive suppliers remain visible for history.
3. PATCH `http://localhost:8080/api/v1/suppliers/{supplierId}`, replacing the placeholder with data.id. Send the current version from the last response.

```json
{
  "contactName": "Ravi",
  "email": null,
  "active": false,
  "version": 0
}
```

Expect HTTP 200 and the updated supplier. Omitted fields retain their values. Explicit null clears optional contactName, email or phone. Name and active cannot be cleared. Actual changes increase version. Reusing an old version returns HTTP 409 VERSION_CONFLICT. Reload the supplier from the list before retrying.

Follow SupplierController -> SupplierService -> SupplierRepository -> PostgreSQL. The controller validates the request and wraps the response. PATCH retains the supplied field names so the service can distinguish omitted fields from explicit null. The service normalizes text and applies updates in one transaction. The repository derives its queries from method names. Hibernate's version check also detects simultaneous conflicting writes.

Run `.\mvnw.cmd -Dtest=SupplierControllerIntegrationTest test` with the test database selected. The test covers persistence after restart, case-insensitive search, pagination, optional fields, partial updates, stale versions, input validation and separation from another store.

The React catalog and receiving screens now use product and supplier data from these APIs.

See the [feature delivery plan](FreshLoop_Documents/08_30_DAY_DELIVERY_PLAN.md), [planning handbook](FreshLoop_Documents/00_START_HERE.md), and [open decisions](FreshLoop_Documents/10_REVIEW_AND_DECISION_LOG.md#open-decisions-and-dependencies).
## Supplier returns

Restart the backend to apply Flyway V017, then open a batch in Inventory and
choose **Record supplier return**. ADMIN and MANAGER users can enter the whole
quantity physically sent back and a required reason. The server deducts the
current batch balance and records a signed `SUPPLIER_RETURN` movement, while
the original receipt and purchase-order delivery remain immutable. The write
requires the current batch version and an `Idempotency-Key`; an uncertain
response must retry the same request. Return history is available from the
batch detail screen and `GET /api/v1/batches/{batchId}/supplier-returns`.

## Low-stock reorder alerts

Flyway V018 adds a per-product **Reorder point**. Set it while creating or
editing a product; use `0` to disable the alert. The next successful analysis
opens a `LOW_STOCK` alert when eligible analyzed stock is at or below that
point, including zero-stock batches. Zero-stock batches are explained as
`OUT_OF_STOCK` without producing a misleading numeric forecast. The alert
follows the existing review lifecycle and links directly to Purchase Orders
for the manager to decide and place the order manually.

Products can also store an optional active preferred supplier and a default
order quantity. Low-stock purchase-order drafts use those settings when they
are still valid; supplier ownership and activity are validated by the product
service, and deleting a supplier clears its product preference.
