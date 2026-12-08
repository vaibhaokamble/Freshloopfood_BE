# Email Verification Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Add a real Gmail-backed one-time email-code verification flow to the existing Spring Security session authentication.

**Architecture:** Signup creates an inactive user and a short-lived hashed verification code, then sends the code through Spring Mail. A public verification endpoint activates the user; normal login remains blocked until activation.

**Tech Stack:** Spring Boot 4.2, Spring Security, Spring Data JPA, Flyway, PostgreSQL, Spring Mail, JUnit/Mockito.

**Spec:** User request in chat on 2026-12-06.

## Global Constraints

- Gmail SMTP credentials must come from environment variables and never be committed.
- Verification codes are never persisted in plaintext or returned by the API.
- Existing session, CSRF, role, and login-throttling behavior remains in place.

## Review Focus

- Expired or already-used codes must not activate an account; covered by verification service tests.
- SMTP failure must not leave a partially usable account; covered by signup service tests.
- Unverified credentials must not authenticate; covered by security tests.
- Code comparison must be constant-time via a password encoder; covered by verification service tests.
- Existing signup/login tests and migrations must remain compatible; covered by the full Maven test suite.

### Task 1: Verification persistence and mail configuration

**Files:** migration, AppUser, verification entity/repository, pom, application.properties, mail service.

- [ ] Add schema and mail configuration using environment placeholders.
- [ ] Add failing persistence/service tests.
- [ ] Implement minimum persistence and sender code.
- [ ] Run focused tests.

### Task 2: Signup and verification behavior

**Files:** SignUpRequest, SignUpService, verification service, AuthenticationController, SecurityConfiguration, auth tests.

- [ ] Add failing tests for inactive signup, code delivery, successful verification, expiry, and failed login.
- [ ] Implement the minimum flow.
- [ ] Run focused and full Maven tests.

### Task 3: Developer configuration handoff

**Files:** README and environment example.

- [ ] Document `FRESHLOOP_MAIL_USERNAME` and `FRESHLOOP_MAIL_PASSWORD` without real values.
- [ ] Verify no secret appears in tracked files.
