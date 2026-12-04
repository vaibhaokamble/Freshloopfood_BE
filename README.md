# FreshLoop backend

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

Spring Security is deferred during local feature development. Start the backend normally and choose No Auth in Postman.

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

Next is the React catalog screen using product and supplier data.

See the [feature delivery plan](FreshLoop_Documents/08_30_DAY_DELIVERY_PLAN.md), [planning handbook](FreshLoop_Documents/00_START_HERE.md), and [open decisions](FreshLoop_Documents/10_REVIEW_AND_DECISION_LOG.md#open-decisions-and-dependencies).
