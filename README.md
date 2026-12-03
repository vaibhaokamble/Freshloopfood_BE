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

**Progress:** The backend foundation is complete. Product persistence is the first increment of the catalog feature. Product HTTP routes, supplier workflows, and React catalog screens are upcoming increments.

See the [feature delivery plan](FreshLoop_Documents/08_30_DAY_DELIVERY_PLAN.md), [planning handbook](FreshLoop_Documents/00_START_HERE.md), and [open decisions](FreshLoop_Documents/10_REVIEW_AND_DECISION_LOG.md#open-decisions-and-dependencies).
