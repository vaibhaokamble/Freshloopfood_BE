# Forgot password

## Flow

Login → Forgot password → registered email → reset code and new password with
confirmation → login with a success message. No session is created by a reset.
Unverified users continue to use email verification recovery instead.

## API

Both endpoints are public, require CSRF, and use the existing session cookie.

- POST `/api/v1/auth/request-password-reset` with `{"email":"owner@example.com"}`.
  Returns 202 with generic guidance for known/unknown/inactive addresses. Only active
  accounts receive an email. Cooldown/hourly-limit errors return 429.
- POST `/api/v1/auth/reset-password` with email, six-digit string code, password and
  confirmation. Returns 200 on success; invalid/expired/used codes return 400 and locked
  codes return 429. Password mismatch or invalid fields return 400 with field errors.

## Decisions

- Password reset has its own table, repository and service. Signup verification codes
  cannot authorize a password reset without a matching password-reset record.
- Codes are generated securely, hashed with BCrypt, expire after ten minutes and are
  single-use. Resending replaces the previous code with a different one.
- Enforce 60 seconds between sends, five incorrect attempts per code, and ten sends
  per account per hour. An address-based request limiter additionally restricts requests.
- Account row locks serialize reset/resend operations. Failed-attempt updates commit
  on expected validation failures. Mail failures roll back code changes.
- Passwords require at least twelve characters and at most 72 UTF-8 bytes, matching
  BCrypt's input limit. Confirmation is checked by the backend as well as the form.
- Reset increments the account's session version. Each authenticated request checks
  that version and active state, invalidates stale sessions, and clears authentication.
  Existing in-flight requests may finish; subsequent requests must authenticate again.
- Passwords and codes remain only in component state, never browser storage or logs.

## Deployment

Restart the backend to apply `V013__password_reset.sql`. Existing users receive session
version zero. Configure the existing database and Gmail environment variables normally.
No new mail credentials or external service is needed.

## Tests

Service tests cover changed-password authentication, consumed/expired codes, lockout,
resend replacement, cooldown/window limits, inactive/unknown accounts and missing sender.
Controller tests exercise real CSRF handling, password confirmation, strength/byte limits
and generic accepted responses. The HTTP-flow test uses real authentication/reset services
and security filters with mocked repositories to check old-session invalidation and login
with the new password. Frontend API tests check endpoint, payload, CSRF and cookie fields.

Live PostgreSQL migration, transaction rollback/concurrency, real Gmail delivery and
interactive browser testing remain environment checks; they are not established by mocks.
