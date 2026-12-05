# Demand analysis and risk review

Implement REQ-06 as one end-to-end module, using completed sales over seven complete store-local days, first-receipt observation dates and current positive physical stock. Persist immutable generations, preserve the last complete generation on failure, and show calculation inputs and freshness in React. Keep UUID/Lombok/derived repositories and the existing charcoal/ivory/copper UI. The owner approved documentation updates and local commits after verification.

## Decisions

- Reuse current sale, observation-date, batch and revision sources. Waste and today's sales do not enter historical demand. Low/no history must remain explicit. No invented forecasts for missing observation days.
- Allocate cumulative expected demand in expiry/received-date/UUID order; excluded stock does not consume demand. Product inactivity, blocked state and reached expiry make forecasts unavailable while stock remains visible.
- Run manually and synchronously in the current single-instance application. A nonblocking in-process lock reports ANALYSIS_RUNNING; the database store row lock protects a consistent committed inventory revision without handwritten repository queries. No advisory SQL. Failed attempts are recorded separately after rollback. Multi-instance coordination and daily scheduling remain future work.
- Snapshot exact input quantities and decimal calculations; document persisted precision. Publish run/snapshots/audit atomically. Never change physical stock, ledgers, prices or sales while analyzing.
- Freshness compares generation revision and store business date; midnight alone can make a generation stale. History/detail always use stored inputs. Failed latest attempt does not erase the successful snapshot.
- Implement Risk Review with run/refresh, band/product filters, paging and explanatory detail. Alert episodes/acknowledgment/resolution, scheduler and dashboard are separate modules.

## Verification

- [x] Implement and unit-test calculator examples, boundaries, no history, partial history, zero sales and cumulative FEFO demand.
- [x] Add V008 run/snapshot schema, derived repository API and consistent generation/read/failure handling.
- [x] Verify PostgreSQL publication, rollback, store scope, revision/midnight freshness, filtering and competing runs.
- [x] Build connected Risk Review and inspect run, failure/never-run, filters, stale refresh, details and responsive layouts.
- [x] Complete full backend/frontend checks and review; document evidence, stop isolated services and commit both repositories locally.
