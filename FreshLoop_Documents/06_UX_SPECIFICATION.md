# User workflow and interface specification

## Current React catalog implementation

The frontend repository implements Products and Suppliers using React JavaScript and Vite. Products support search, status filters, sorting, pagination, creation and detail viewing. Suppliers support search, sorting, pagination, creation, editing, contact clearing and deactivation. Both screens use API data and display validation messages, loading, empty and backend-error states. Login and role-specific views remain deferred with Spring Security.

The current design uses charcoal navigation (#292625), ivory surfaces (#fffdfa), copper actions (#a54d31), warm taupe secondary text (#71645b), compact tables and modal drawer forms. Shared CSS color variables cover all interactive states. DM Sans and Bricolage Grotesque provide the typography. The source is organized into app, features/products, features/suppliers and shared API, hooks and components.

Browser testing against a disposable PostgreSQL database verified product creation/search/pagination/detail, duplicate feedback, supplier creation/contact clearing/deactivation, stale-version feedback and Escape/focus restoration. The later palette refresh was visually reviewed at 360, 768 and 1280 pixels. The scrolling table contains its hidden accessibility label, preventing horizontal page overflow. Eight primary text/background combinations passed a 4.5:1 contrast check.

## Navigation and role experience

After login, ADMIN and MANAGER see Dashboard, Products, Suppliers, Inventory, Receive Stock, Sales, Risk Review, Waste, and Audit. ADMIN also sees Settings. CLERK sees Products, Inventory, and Sales and lands on Sales. Read-only catalog and inventory fields follow the API role rules. Show user role, store name, and logout in the account area. Label seeded environments Synthetic demo data.

Use consistent names throughout the product. The action Receive Stock opens a receipt form. The action Record Sale opens the one-product sale form. Potential surplus appears in risk views. Actual waste appears in the waste log. Physical quantity and saleable quantity are clearly labeled wherever both are displayed.

## Screen 1 — Sign in

Provide labeled username and password inputs, a password visibility control, and a sign-in action. Allow password manager autofill. Show one generic credential error. After successful sign-in, route by role. On session expiry retain safe, unsent form data in memory where practical, ask for login, and return to the previous page. Never automatically resubmit a stock-changing form after login.

## Screen 2 — Dashboard

Show the FRD metric cards with units, date range, source timestamp, and clickable filters. Put unresolved review items near the top. Show latest analysis status and a Run Analysis action for managers. Display null estimates as Analysis needed. Retain previous complete values with a visible stale indicator when inventory changes. A failed run provides a retry action and last-success time.

## Screen 3 — Products and suppliers

Products table columns are SKU, name, unit, price, active status, and actions. Search has a clear control and a results count. ADMIN can open create/edit forms. Deactivation confirmation explains that receiving and sales will stop for that product. The unit field becomes read-only after first receipt.

Supplier list shows name, active status, and optional contact fields for ADMIN/MANAGER. The clerk sees supplier names when needed and no unnecessary contact data. ADMIN creates and edits. Product validation places the duplicate-SKU message beside SKU without clearing the rest of the form.

## Screen 4 — Receive Stock

Fields are active product selector, active supplier selector, batch code, quantity, unit cost, received date, and expiry date. Show the product's unit next to quantity. Supply clear date labels and the store timezone. Received date defaults to today. Expiry is deliberately entered, with no guessed default.

Before confirmation, show product, batch, quantity, receipt date, and expiry date in a readable summary. While submitting show progress and disable the action. On success show a receipt confirmation with View Batch and Receive Another actions. On uncertain network failure keep the original idempotency key and provide Retry Submission. On known validation failure preserve input and allow correction.

## Screen 5 — Inventory and batch detail

Inventory rows show product, batch code, expiry date, physical quantity, eligibility, and status. Use text labels with any color. Default ordering follows FEFO, while expired/blocked entries remain identifiable. Filters cover product, eligibility, status, and include empty. Each row opens batch detail.

Batch detail shows immutable receipt facts, balance, eligibility reason, and history. Managers can block or unblock with a required reason and view the movement ledger. Show the effect of blocking before confirmation. When the status version changed in another session, refresh the detail and ask the user to review current state.

## Screen 6 — Record Sale and sale history

Select active product and positive quantity. Show current saleable quantity and current price as a dated view. Explain that final allocation is confirmed on submission. The result displays sale ID, quantity, captured unit price, total, and batch allocations. A stock conflict refreshes quantity and preserves the requested amount for correction. One row per allocation makes the FEFO result inspectable.

Sale history shows time, product, quantity, total, and actor. Detail expands allocations. The same idempotent retry returns the saved sale and confirmation. A successful sale triggers inventory refresh and marks forecast data stale.

## Screen 7 — Risk Review

List batch, expiry, physical quantity, eligibility, potential surplus, exposure, band, confidence, alert state, and calculation time. Provide filters for band, alert type, and state. Opening a row shows historical window, sales total, observed days, D, days remaining, prior FEFO demand allocation, and resulting estimate.

Use Review and Acknowledge actions. Resolution requires a note. Review confirmation explains its actual effect, which is to record a manager decision. Stock-changing actions have separate confirmations. A new condition episode is visibly separate from prior reviewed episodes. Show empty, never-run, running, stale, low-history, and failed-analysis states explicitly.

## Screen 8 — Waste log

Select batch, display current physical quantity, enter disposed quantity and reason, and request a note for OTHER. Ask the user to confirm actual disposal before submitting. Success links to the waste event and batch ledger. Prevent quantity greater than the displayed balance locally, then enforce current balance on the server. A concurrent stock conflict refreshes the batch.

History shows time, product/batch, quantity and unit, reason, actor, and cost-based value. Provide date filtering and label the valuation basis. Avoid presenting waste as a forecast.

## Screen 9 — Settings and audit

Settings show the fixed timezone, currency, lookback, and an editable near-expiry window for ADMIN. Explain that changing the review window takes effect on the next analysis. Audit shows actor, time, operation, entity, reason, and safe before/after fields, with pagination. Missing optional contact details display an em dash or simple empty value.

## Shared interaction and accessibility checks

- Each page has loading, empty, error, and populated states. Empty states offer the next allowed action.
- Labels are associated with inputs. Required fields are stated in text. Put a form error summary above the form and associate inline errors with fields.
- Keyboard users can reach every action, open/close dialogs, and return focus to the initiating control. Escape closes a cancellable dialog. Dangerous confirmations require an explicit action.
- Use visible focus, sufficient text contrast, and text status labels. Announce asynchronous success/error messages through an appropriate live region.
- Test at widths of 360, 768, and 1280 pixels. Forms fit without horizontal overflow. Tables may scroll inside a clearly labeled region or use a compact row layout.
- Dates display in an unambiguous day-month-year style with store timezone indicated nearby. Server requests retain ISO dates. Currency uses INR formatting and quantity always names its unit.
- Store only unsent transient UI state in React. Refetch server inventory after successful writes. Avoid maintaining independent copies of calculated balances in several components.

## First feature sketch

Receive Stock page contains a product selector and supplier selector, followed by lot facts and a confirmation area. Below the form, display the two most recently received batches with their quantity and expiry. This is enough to demonstrate the first complete vertical feature before adding dashboard polish.
