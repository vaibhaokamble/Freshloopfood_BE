# FreshLoop backend

FreshLoop helps a single food store track stock by batch. The planned release follows a delivery from receipt through sale, allocates the earliest-expiring eligible stock first, and lets a manager review likely surplus and record actual waste. The backend uses Spring Boot. PostgreSQL persistence starts on Day 2, and the React client has a separate repository.

## Run locally

Install JDK 21 and open PowerShell in the backend repository. The Maven wrapper downloads Maven and dependencies on the first build.

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd spring-boot:run
```

In a second terminal, run `curl.exe http://localhost:8080/actuator/health`. A healthy backend returns a JSON response with `"status":"UP"`. Press Ctrl+C in the server terminal to stop it. Day 1 runs without a database.

## Day 1 task — completed on 3 December 2026

- [x] Read the [product requirements](FreshLoop_Documents/01_PRD.md) and summarize the release scope above.
- [x] Review the [open decisions](FreshLoop_Documents/10_REVIEW_AND_DECISION_LOG.md#open-decisions-and-dependencies). Store policies, competition requirements, schedule, and hosting budget still need confirmation.
- [x] Use the existing backend checkout with its configured GitHub origin. Keep this milestone local at the owner's request.
- [x] Check the toolchain. Java 21.0.13, Git 2.56.1, Node 26.13.1, and npm 11.20.0 were available. The build pins Maven 3.10.2 and Spring Boot 4.2.0. The PostgreSQL CLI was absent from PATH.
- [x] Run a clean build, pass the Spring context test (1 passed), start the packaged JAR, and verify that the health endpoint reports `UP`.

**Next task:** Connect PostgreSQL, apply the first Flyway migration, and verify that a saved product can be retrieved after restarting the backend.

See the [planning handbook](FreshLoop_Documents/00_START_HERE.md) and [30-day delivery plan](FreshLoop_Documents/08_30_DAY_DELIVERY_PLAN.md).
