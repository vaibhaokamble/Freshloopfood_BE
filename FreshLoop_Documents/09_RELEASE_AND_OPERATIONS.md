# Setup, release, operations, and demonstration guide

## Repository and configuration plan

Use backend/, frontend/, docs/, and a root README. Add infrastructure configuration when used. The documentation directory contains this package. Keep build artifacts and node_modules out of Git. Commit frontend lockfile, Maven wrapper, migrations, and example configuration containing placeholders only.

Required configuration includes database URL/user/password, application origin, store timezone, session timeout, optional demo seed flag, and initial admin password delivered through a secret channel. Application secrets belong in environment settings. The application validates required configuration at startup and fails with a safe missing-setting message. Keep the store timezone fixed after operational records exist until a migration policy is defined.

## Planned local startup procedure

1. Install the Java version selected in TRD, compatible Node, PostgreSQL, and optionally Docker. Record actual versions in README after setup.
2. Create a dedicated application database and restricted account. Set connection values through local environment configuration excluded from Git.
3. Start PostgreSQL. Run the backend through the Maven wrapper. Flyway applies migrations and Hibernate validates mappings. Check readiness and startup logs.
4. Bootstrap the store and initial user with a controlled local command. Seed synthetic samples only when explicitly enabled for the demo environment.
5. Install frontend dependencies from the lockfile. Run Vite with its /api proxy configured to the backend. Verify login and CSRF flow through that proxy.
6. Complete product -> two receipts -> sale -> analysis -> review -> waste. Restart backend and browser and verify persisted history.
7. Write exact tested commands and expected ports in README. These are implementation tasks until a repository exists.

A proposed port convention is backend 8080, frontend 5173, and PostgreSQL 5432. Change it if a port is occupied and update the proxy and README together.

## CI quality gates

On pull request or main-branch push, use the pinned Java and Node versions. Run backend compilation and meaningful unit/integration tests, including a PostgreSQL service or Testcontainers. Run frontend clean dependency installation, component tests, linting if configured, and production build. Add the browser workflow when the test environment supports it. Fail on an actual failed command and retain test reports.

Avoid publishing secrets in job logs. Use dedicated test credentials. Apply migrations to a disposable database. Capture test counts and exit status. A disabled or skipped database suite must be shown as skipped, with a release follow-up. Pin reusable action versions when setting up the workflow and record the selected versions.

## Deployment procedure

Choose a provider after checking cost and Java/PostgreSQL support. Build the backend artifact and React static bundle from the tested commit. Use a reverse proxy or backend static serving for one HTTPS origin. Configure secrets, Secure cookies, allowed origin, database TLS when required, and protected management endpoints. Run migrations once in a controlled release step. Maintain one application instance for the initial in-memory-session design.

Before switching traffic, back up the database and test readiness. Perform a login and read-only lookup, then a synthetic stock write in an isolated demo dataset. Verify the chosen commit and migration version. Keep the previous application artifact. Roll back application code only when the schema remains compatible. Use a forward fix or tested restore when schema changes prevent rollback. Never assume reverting code reverts stored data.

## Backup and restore

For a deployed demo, schedule a daily PostgreSQL backup and take another before migrations. Proposed retention is seven daily copies in access-controlled storage. Exact retention and costs need provider confirmation. A backup is useful only after a restore has been tested.

Restore into a separate database, validate schema version, count key tables, run ledger reconciliation, and retrieve a known sale and receipt. Record backup time, restore duration, and result. Proposed recovery targets are up to 24 hours of data loss and recovery within four hours for a small demo, subject to actual rehearsal. No backup or recovery capability is established by this document alone.

## Monitoring and troubleshooting

- If the app starts but readiness fails, check database connectivity, credentials, migration outcome, and connection pool saturation. Keep raw secrets out of diagnostics.
- If a sale returns insufficient stock, inspect current eligibility and balances. Refresh the client. A displayed earlier quantity may have changed.
- If a request times out after submission, retry with its original idempotency key and payload to recover the committed result safely.
- If inventory is busy, let the current transaction finish and retry with the original key. Check long transactions and lock metrics if the issue repeats.
- If analysis fails, retain the previous complete generation, show its age, inspect the correlation ID and sanitized job error, repair the cause, and rerun.
- If the ledger differs from a batch balance, pause stock-changing actions, preserve a backup and logs, identify the source transaction, and prepare a reviewed audited correction. Direct unrecorded balance editing conceals the defect.
- If session login fails after restart, log in again. If CSRF fails, refresh the token through the configured endpoint and check cookie/origin settings.

## Demo dataset and script

Use synthetic products, suppliers, actors, and sales. The fixed test fixture uses 3 December as its controlled business date. The live demo seed derives future expiry dates from the current store date so the demonstration remains usable. Seed seven completed days of clearly synthetic sales for forecast examples, with matching stock history and reconciliation.

For FEFO, seed batch A with 40 and an earlier expiry, batch B with 35 and a later expiry. Sell 50 and show the 40+10 allocation. For forecasting, use a separate demonstration product with 100 units, five days remaining, 84 units sold across seven completed days, and price 30.00. This avoids mixing a post-sale balance with the standalone 100-unit forecast example.

| Time | Story | Proof |
| --- | --- | --- |
| First 25 seconds | Explain batch expiry and likely surplus | One store and a visible inventory list |
| Next 35 seconds | Receive a dated delivery | Receipt, batch, and ledger entry |
| Next 35 seconds | Record a sale | FEFO allocation and updated balances |
| Next 35 seconds | Open a risk calculation | 100 units, D=12, five days, surplus 40 |
| Next 30 seconds | Record review and actual waste separately | Review history and distinct waste movement |
| Final 20 seconds | Explain implementation and evidence | Three-layer architecture and actual test results |

Keep a backup video and screenshots of actual behavior, with no credential or token visible. Show any unfinished feature as planned in release notes. State that demo metrics are synthetic. Verify the organizer's format before final submission.

## Submission and handover checklist

- Confirm official deadline, judging criteria, repository visibility, license expectations, required video length, and accepted deployment format.
- Provide source repository, tested commit/tag, README, Markdown documents, PDF handbook, setup instructions, and an example environment template.
- Provide the actual test report, demo recording, known limitations, architecture sketch, and migration/run process.
- Verify a fresh reviewer can start the app and complete the core journey.
- Confirm public artifacts contain no secrets or real personal data.
- Record feature completion against the PRD and any intentional scope changes.

## Post-demo evolution

Collect user feedback on receiving speed, confusing stock labels, and forecast usefulness. Measure forecast error against later observed sales while acknowledging stockout bias. Add purchasing or multi-location workflows after the existing ledger and permissions remain dependable. Revisit operational food handling, privacy, legal retention, and partner requirements with appropriate owners before real store adoption.
