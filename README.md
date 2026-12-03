# FreshLoop backend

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
2. Read [Product](src/main/java/com/freshloop/catalog/entity/Product.java). Creating Milk 500 ml converts its SKU to uppercase and represents its INR price as an exact decimal.
3. Read [ProductRepository](src/main/java/com/freshloop/catalog/repository/ProductRepository.java). Spring Data implements the save operation and the lookup by store and product ID.
4. Follow [ProductRepositoryIntegrationTest](src/test/java/com/freshloop/catalog/repository/ProductRepositoryIntegrationTest.java). It saves milk at INR 30.00, closes Spring Boot and its connection pool, starts a fresh application context, then looks up the committed row. It also exercises a different store ID and a duplicate SKU.
5. Repeat only this checkpoint with the test database selected by running `.\mvnw.cmd -Dtest=ProductRepositoryIntegrationTest test`. Trace which fields Java sets and which values PostgreSQL supplies at insertion.

## Learn the product API checkpoint

1. Follow `POST /api/v1/products` in [ProductController](src/main/java/com/freshloop/catalog/controller/ProductController.java). The request body contains `{"sku":"milk-500","name":"Milk 500 ml","unit":"packet","sellingPrice":"30.00"}`. Spring validates the fields before the controller calls the service.
2. Follow [ProductService](src/main/java/com/freshloop/catalog/service/ProductService.java). It resolves the signed-in user's active store membership from PostgreSQL, checks for the administrator role, and saves the product in a transaction. The response includes a string ID and a Location header.
3. Follow `GET /api/v1/products/{productId}` after restarting the application. A member of the same store can retrieve the product. An unknown ID or a product in another store returns 404.
4. With the test database selected, run `.\mvnw.cmd -Dtest=ProductControllerIntegrationTest test`. The [controller integration test](src/test/java/com/freshloop/catalog/controller/ProductControllerIntegrationTest.java) supplies test identities through Spring Security, exercises the request pipeline and CSRF checks, and verifies stored data in PostgreSQL. Try tracing the two paths for a zero price (400) and a duplicate SKU (409).

## Learn product listing and search

Call `GET /api/v1/products?q=milk&active=true&page=0&size=20&sort=name` through an authenticated request. The test supplies that identity while interactive sign-in is pending.

1. The controller reads the query parameters. Search text matches the product name or SKU, ignoring case. An omitted active filter includes both active and inactive products.
2. The service resolves the user's store, validates the pagination and sort, and caps page size at 100. Sort accepts name, sku or createdAt in ascending order, with the ID as a stable tie-breaker.
3. The repository queries only that store. Search characters such as percent are literal text. PostgreSQL retrieves the requested page and counts matching rows.
4. The response contains items, page, size, totalElements and totalPages. The frontend can use these values to display results and enable the next-page control.
5. Run `.\mvnw.cmd -Dtest=ProductControllerIntegrationTest test` with the test database selected. Its listing checks cover case-insensitive search, active filters, store isolation, pages, empty results, size limits and invalid input.

Next in the catalog are supplier basics and the React catalog screen. Interactive sign-in is scheduled for the authentication feature.

See the [feature delivery plan](FreshLoop_Documents/08_30_DAY_DELIVERY_PLAN.md), [planning handbook](FreshLoop_Documents/00_START_HERE.md), and [open decisions](FreshLoop_Documents/10_REVIEW_AND_DECISION_LOG.md#open-decisions-and-dependencies).
