# Thirty-day learning and delivery plan

## Planning assumptions

This is a relative sequence from your chosen Day 1. It assumes about three focused hours daily, basic Java familiarity, and access to a local PostgreSQL instance. It does not set a competition deadline. Confirm the organizer's rules and available time early. If a task needs longer, keep its acceptance criterion and shift later tasks. Reduce the should-have scope before weakening stock correctness.

## Daily routine

Spend roughly 20 minutes understanding the selected requirement, 100 minutes implementing the smallest useful change, 40 minutes verifying and fixing it, and 20 minutes reviewing the diff, updating notes, committing, and pushing. Treat these as adjustable time boxes. Each day should end with a clear tested result or an honest record of the remaining failure.

For each module follow screen sketch -> backend and database -> API checks -> React connection -> end-to-end check -> commit and push. Define the input, rule, saved data, response, and failure behavior before coding. Do not wait for every backend feature to finish before building the first React page.

## Day-by-day tasks

| Day | Build and learn | Visible completion check | Suggested commit theme |
| --- | --- | --- | --- |
| 1 | Read PRD; record open decisions; create GitHub repository and README; install/check toolchain; start Spring Boot | Backend starts and scope is written | Initialize FreshLoop project |
| 2 | Connect PostgreSQL; configure Flyway; create store, user, catalog schema and first product | Restart and retrieve saved product | Persist product catalog |
| 3 | Add product validation, duplicate SKU handling, and supplier basics | Valid data persists; duplicate fails | Validate catalog and suppliers |
| 4 | Create React JavaScript app; sketch Receive Stock; connect product/supplier listing | Browser lists real database records | Connect React catalog |
| 5 | Add receipt/batch schema, ledger, shared audit/idempotency infrastructure, and product lock | One receipt creates +quantity ledger entry | Receive traceable batches |
| 6 | Add receipt dates, duplicate protection, rollback checks, and safe retry | Same key creates one receipt | Protect receipt integrity |
| 7 | Connect React receiving form and batch list; integrate first feature | Two milk deliveries survive refresh/restart | Complete receiving workflow |
| 8 | Add login/logout, demo-user bootstrap, role rules, session/CSRF integration | Three roles log in; clerk receipt denied | Add secure role access |
| 9 | Add inventory detail, FEFO ordering, physical/eligible labels, block/unblock | Block preserves quantity and stops eligibility | Add inventory inspection |
| 10 | Add sale and allocation schema and service | 50-unit sale splits 40 and 10 | Allocate sales in FEFO order |
| 11 | Add sale transaction, source movements, price snapshot, and idempotency | Failed sale leaves no partial writes | Make sales atomic and retryable |
| 12 | Write PostgreSQL concurrency and midnight eligibility tests | Two sales of four from five produce one success | Verify concurrent stock safety |
| 13 | Build React sale form, confirmation, allocations, and history | Browser shows exact saved allocation | Connect sale workflow |
| 14 | Add waste event transaction, reason rules, and cost snapshot | Waste reconciles with ledger | Record actual waste |
| 15 | Build waste form/history and movement view; review first half | Receipt, sale, and waste balances reconcile | Complete stock history workflow |
| 16 | Implement seven-day observation window, zero-day handling, and demand baseline | Fixed fixtures produce expected D | Calculate demand baseline |
| 17 | Implement cumulative multi-batch forecast, bands, and exposure | Both worked examples pass | Estimate batch surplus |
| 18 | Add generation storage, revision freshness, and manual analysis locking | Failure preserves prior complete generation | Publish consistent analysis |
| 19 | Add alert episodes and acknowledge/resolve transitions | Persistent condition creates one episode | Track review decisions |
| 20 | Connect Risk Review table, calculation detail, and review controls | Manager can explain inputs and record review | Connect expiry review |
| 21 | Add daily schedule, job status, failed-run visibility; keep manual fallback | Duplicate triggers cannot publish twice | Add observable daily analysis |
| 22 | Add dashboard metrics and source queries | Cards match database results | Add operational dashboard |
| 23 | Review keyboard use, small screens, loading/error/empty states | Complete core forms with keyboard | Improve form usability |
| 24 | Audit all role routes, session expiry, CSRF, input bounds, and log redaction | Unauthorized writes and secret exposure checks pass | Harden access and errors |
| 25 | Run integration suite and browser journey; fix highest-impact defects | Core acceptance matrix is populated | Verify complete core workflow |
| 26 | Add reproducible local containers and CI checks | Fresh checkout can build and tests report truthfully | Automate build verification |
| 27 | Rehearse fresh setup, upgrade, backup, and restore; update README | Restored data reconciles | Verify release recovery |
| 28 | Attempt budget-approved deployment, measure demo load, and fix release blockers | Local demo verified; deployed state recorded | Prepare release candidate |
| 29 | Seed/rehearse three-minute story; capture genuine evidence and backup video | Another person can follow the demo | Prepare demonstration evidence |
| 30 | Run final gates, review known gaps, tag tested release, package submission | Required files/links match confirmed organizer rules | Publish verified release |

Daily commits follow actual changes. Split or combine the suggested themes to match working increments. Never create fake successful evidence to satisfy a daily streak. Keep secrets, real customer records, and generated dependencies out of Git.

## Milestone gates

- Day 7 gate is a working receive-to-list feature through all three technologies.
- Day 15 gate is traceable receiving, selling, waste, and safe stock balances.
- Day 21 gate is explainable risk and a recorded manager decision.
- Day 27 gate is a reproducible release and tested recovery.
- Day 30 gate is a verified submission package based on confirmed competition requirements.

## Task issue template

```text
Title: Receive two batches of one product
Requirement: REQ-03 / AC-03
User goal: A manager records deliveries with separate expiry dates.
Inputs: Product, supplier, batch code, quantity, cost, dates.
Rules: Valid dates; unique batch; authorized role; safe retry.
Acceptance: Two distinct batches survive restart with matching ledger entries.
Checks to run: Valid receipt, duplicate retry, invalid expiry, clerk denial.
Daily result: What was implemented and what actually passed.
Next step: The first missing acceptance condition.
```

## GitHub workflow

Use a main branch that remains demonstrable. Create a short feature branch per coherent feature when practical. Before committing inspect git status and the diff, run affected checks, and confirm no secrets or unnecessary generated assets are staged. Use a meaningful commit message describing behavior. Push daily to the intended repository. On a solo project, use a pull request when a reviewable feature is ready and record its tests and known gaps. Branch protection and CI can be added after the first working slice.

Keep one issue in progress wherever possible. Link requirement and test IDs to issues. End the day by recording what passed, what failed, and the exact next task. The next morning begin with that issue. Screenshots support evidence only when they show actual work and omit secrets.

## Working with ChatGPT or Codex

Ask for an explanation of one feature's data model, rule, and failure cases before implementation. Then request the smallest complete change with checks. Read changed files, ask about unfamiliar code, and explain the request flow in your own words. Use review feedback to fix a specific defect and rerun the affected check. Maintain your own understanding of quantities, dates, and transactions.

## If the schedule slips

Preserve catalog, direct receipt, ledger, FEFO sale, concurrency protection, baseline risk, review, and actual waste. Reduce chart polish, defer external hosting if unavailable, and use manual analysis if scheduling is unfinished. Keep role enforcement before any public demo. Record the scope change in PRD and release notes and maintain a reliable local demonstration.
