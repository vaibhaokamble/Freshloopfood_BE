# OTP resend and account verification recovery

## Accepted flow

Signup sends a code and opens verification. The user can resend after a cooldown,
continue verification after refreshing, or reopen verification from the login screen.
Successful verification activates the account and returns to login without starting a session.

## Policy and implementation

- Codes last 10 minutes and remain hashed in storage.
- Five incorrect attempts lock the current code, including attempts to use the correct
  code after lockout. A resend generates a different code and resets the attempt counter.
- Resend requires at least 60 seconds since the last successful send.
- At most ten codes per account are issued in a one-hour window, including the initial code.
- The existing request limiter additionally caps repeated resend calls per address/email.
- Resend and verification lock the account row to serialize concurrent operations.
- Incorrect-attempt changes are committed despite the expected validation exception.
- Unknown and active accounts receive the same generic accepted resend response; no email
  is sent to them. SMTP failures roll back replacement of the current code.
- Mail configuration and secrets continue to come from environment variables.

## API

POST `/api/v1/auth/resend-verification` with JSON `{"email":"owner@example.com"}`.
Both verification endpoints remain public but require the session's CSRF token.
Success returns 202 with generic delivery guidance. Cooldown, send-limit and attempt-limit
errors return 429 with OTP_COOLDOWN, OTP_SEND_LIMIT or OTP_ATTEMPTS_EXCEEDED respectively.
Invalid or expired codes return 400 EMAIL_VERIFICATION_INVALID.
The additional request throttle returns 429 RATE_LIMITED with Retry-After.

## Frontend

The verification screen shows a resend countdown, recovery email form and explicit errors.
Login includes a Verify your email link. Only the pending email is kept in sessionStorage
to restore the screen after refresh; passwords and OTPs are never stored there.
Clearing storage still permits recovery from the login link.

## Deployment and verification

Restart the backend with its normal PostgreSQL configuration so Flyway applies
`V012__otp_recovery_limits.sql`. V012 preserves existing tokens and initializes their
send timestamps from their existing expiry. It adds persistent counters and a latest-token index.

Automated service tests cover delivery hashes, expiry, replay, fifth-attempt lockout,
cooldown, hourly-window reset, resend replacement, and unknown/verified accounts.
Controller tests cover CSRF, email/code validation and absence of an authenticated session.
Frontend API tests cover matching fields, CSRF headers, leading-zero codes and cooldown errors.

This chat's environment has no configured PostgreSQL connection. Database migration execution,
transaction rollback/concurrency and real Gmail delivery still need a live environment check.
Mail is mocked in automated tests; those tests do not send real emails.
