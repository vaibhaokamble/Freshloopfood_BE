# FreshLoop project review — 7 December 2026

## Scope and evidence

Reviewed product creation/editing, receiving, inventory balance/history, sales allocation,
waste deduction, supplier validation, authentication, mail verification, dashboard totals,
forecast calculation, scheduling, alert review, shared error handling and existing tests.
This is a source review plus the executable checks below, not certification of every route.
Existing uncommitted changes in both repositories were preserved.

## Decisions and fixes

1. Product `unit` describes a measurement, never starting stock. Require a letter in
   create/edit requests; reject `50`, `50.5`, whitespace and punctuation-only units.
   Keep free text such as `packet`, `kg` and `500 ml pack`, including non-English letters.
2. Frontend labels now say Unit of measure, Selling price per unit, Quantity actually
   received and Purchase cost per unit. A receipt confirmation uses Quantity received.
   Receiving help explicitly explains 60 received minus 50 sold leaves 10.
3. Missing SMTP sender configuration now fails with MAIL_UNAVAILABLE before storing a
   verification code. Mail send failures return a controlled 503 response. SMTP requires
   STARTTLS and has finite connection, read and write timeouts.
4. Concurrent duplicate signup handling now reads Hibernate's failed constraint name.
   It does not query PostgreSQL from an already-aborted insert transaction. Username
   and email conflicts keep their distinct field errors.

## UI direction

- Product: stock operations for food-store staff.
- Character: practical, exact, warm.
- World: deliveries, shelf counts and batch records.
- Moments: stock balances and batch movement history.
- Signature: the same explicit unit follows a quantity through receiving and inventory.

Used polish mode: existing palette, layout and type retained. The actionable UI finding
was ambiguous field copy and missing unit validation. No speculative visual redesign.
Copy guidance informed by unslop by Damir Sokolovsky (@heydamir), CC BY 4.0.

## Verification executed

- 32 backend tests passed across product unit validation, authentication, signup,
  verification, login attempts, currency mapping, analysis errors and forecasts.
- New unit and missing-sender regressions failed before their production fixes.
- Concurrent duplicate-email test passed without a second existence query.
- 4 frontend Node tests passed, including the actual signup/OTP API payload contract.
- Frontend production build passed.
- Git diff whitespace checks passed (Git emitted line-ending notices).

## Remaining findings and verification limits

- Database environment variables are absent in this session. No live PostgreSQL startup,
  migration, concurrency or stock reconciliation claim is made.
- ProductControllerIntegrationTest and other legacy API tests still assume public access
  from before Spring Security; fixtures must be migrated to authenticated requests.
- SignUpIntegrationTest needs a controlled test mail sender now that real signup requires
  mail delivery. Tests must not send email to real users.
- OTP has expiry and single-use lookup but lacks a persistent attempt limit and resend/
  recovery flow. Concurrent verification also needs database-backed testing and locking.
- Existing products with numeric unit labels are not silently rewritten. Units with
  saved receipt history remain locked to preserve the meaning of historical quantities.
  Correcting those existing records requires an explicit data-correction decision.
- Dashboard reads sales/waste rows to sum totals; database aggregation should be evaluated
  with realistic volume before optimizing it.
- Scheduled analysis only runs at the configured minute; missed-run recovery is absent.
- No interactive browser session or visual screenshot verification was executed.

## Stock interpretation

The inspected receiving path sets received and available quantity from the actual receipt
quantity. Sales deduct FEFO allocations; waste deducts physical quantity. No stock cap is
derived from the product unit label or selling price. A real receipt of 50 must be recorded
as 50. The software cannot infer an actual shelf count from a mistaken receipt of 60.
