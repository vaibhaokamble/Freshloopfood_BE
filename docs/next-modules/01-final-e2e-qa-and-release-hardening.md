# Module 1: Final end-to-end QA and release hardening

## Goal

Prove the implemented FreshLoop workflows work together against PostgreSQL and in the browser before adding more product behavior.

## Scope

- Backend startup, migrations, authentication, store isolation, and database connectivity.
- Frontend/backend browser smoke tests.
- Purchase orders, partial receiving, cancellation, stock counts, supplier returns, exports, and audit history.
- Error, retry, conflict, permission, and empty-state behavior.

## Implementation steps

1. Provide a disposable PostgreSQL test database and documented environment variables.
2. Add deterministic test fixtures for one store, two users, products, suppliers, batches, and orders.
3. Run the complete backend unit and integration suite.
4. Start backend and frontend with separate logs and health checks.
5. Add browser smoke coverage for the critical workflows.
6. Verify store isolation and Admin/Manager/Clerk permissions.
7. Fix only defects found by the tests; avoid unrelated refactoring.
8. Record commands, known limitations, and release checklist results.

## Acceptance criteria

- Full backend suite passes with PostgreSQL.
- Frontend tests and production build pass.
- Critical browser workflows complete without console errors.
- No unresolved migration, authorization, retry, or data-integrity failures.
