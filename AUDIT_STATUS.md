# Tomato Live — ZIP audit and change log

## Changes made in this delivery

- Added authenticated `POST /api/support/ask` customer-support endpoint.
- Added ownership-scoped order lookup: the endpoint only reads an order where both `id` and the authenticated customer's ID match.
- Added optional Groq chat-completions integration, configurable with `GROQ_API_KEY` and `GROQ_MODEL`.
- Added a grounded fallback response when the API key is absent or the provider call fails. The endpoint returns a `source` field so the UI distinguishes live AI from fallback.
- Added the customer-facing support panel to the React Orders page.
- Documented setup and API usage in README.md.

## Existing project structure observed

- Java 21 / Spring Boot 3.3.5 backend.
- React 18 / Vite frontend.
- PostgreSQL with Flyway migrations, Redis rider-location storage, RabbitMQ dispatch messaging.
- Existing auth, order, dispatch/offer, rider-location, tracking/SSE, payment-webhook and evaluation packages.
- Existing test source tree contains 25 Java test files and 6 frontend test files.

## Verification limitations

- Java 21 is present in the audit environment, but Maven is not installed and the repository has no Maven wrapper. Backend compilation and tests could not be executed here.
- The uploaded frontend `node_modules` contains Windows Rollup optional binaries, not the Linux binary, and its Vitest launcher is not executable in this environment. Frontend tests/build could not be executed here. Run `npm ci` from `frontend` on the Windows development machine, then `npm test` and `npm run build`.
- Docker is not available in this environment; container integration and end-to-end tests remain to be run on the user's machine.
- The repository contains a 100-rider/300-order concurrency integration test (`DispatchConcurrencyIT`). The original Maven configuration did not include Maven Failsafe, so the `*IT` class would not be run by the usual `mvn test` / default Surefire execution. Added Maven Failsafe so `mvn verify` invokes it. Its successful execution still requires PostgreSQL and Redis and has not been verified in this environment. The 50,000-orders/day target has not been independently benchmarked.

## Local verification commands

Backend (from `backend`, with PostgreSQL and Redis available for integration tests):

```powershell
mvn clean verify
```

This runs unit tests and `*IT` integration tests through Surefire and Failsafe respectively.

Frontend (from `frontend`):

```powershell
npm ci
npm test
npm run build
```

Full stack (from project root):

```powershell
docker compose up -d --build
docker compose ps
```

Never commit `.env`; configure `GROQ_API_KEY` only in the local environment.

## Second-pass findings and changes

- Found that `DispatchConcurrencyIT` is named as an integration test (`*IT`) but the original `pom.xml` did not configure Maven Failsafe. Added Failsafe's `integration-test` and `verify` goals so `mvn verify` will discover and execute it.
- Rewrote the README's stale "Next" list so it reflects the current codebase and gives correct local URLs, test commands and AI-support setup.
- The AI support endpoint currently has no dedicated automated tests in the submitted test tree. Add coverage for customer ownership, non-customer role rejection, invalid request validation, provider failure fallback and successful provider response before treating AI support as fully verified.
- No build/test result is claimed by this pass: Maven and Docker are unavailable in this execution environment, and frontend dependencies in the uploaded ZIP are platform-specific. Run the documented commands on the Windows development machine.

## Third-pass changes: AI support test coverage

- Added `SupportControllerTest` covering customer-only access, ownership-scoped order lookup (including not-found for another/missing order), grounded fallback for an assigned rider, and no invented rider/ETA for an unassigned order.
- These are source-level test additions only. They have **not** been executed in this environment because Maven is unavailable; they must be run with `mvn test` on the development machine.
- The Groq response remains an external-model output. A system prompt is a mitigation, not a mathematical guarantee against hallucinations or prompt injection. For high-assurance answers, use deterministic database-derived responses for status/payment/assignment/ETA facts and treat generated prose as optional explanation only.

## Dispatch concurrency benchmark hardening (2026-12-27)

The `DispatchConcurrencyIT` benchmark now checks the evaluation workload explicitly:

- 100 temporary riders with capacity 3 each.
- 300 READY orders dispatched concurrently by 64 worker threads.
- Exactly one active offer for every test order.
- No duplicate active offers per order.
- At least 100 distinct riders used (consistent with capacity 3 for 300 orders).
- No rider capacity violations.
- Completion within the two-minute evaluation window.

Run with `cd backend` then `mvn verify`; Maven Failsafe is configured to execute `*IT` tests during `verify`.

**Execution status:** The benchmark assertions and reporting were added/strengthened in source. This environment does not have Maven or Docker, so the integration benchmark has NOT been executed here. Do not report the 300-order benchmark as passed until `mvn verify` completes successfully against the configured PostgreSQL and Redis services.


## Final engineering configuration review

- Found that the distributable `.env.example` omitted RabbitMQ variables referenced by Docker Compose. Added the six RabbitMQ settings with consistent local defaults.
- Added Compose interpolation defaults for RabbitMQ so missing optional shell variables do not become empty values. The backend still receives the same credentials as the RabbitMQ container.
- Kept `.env` out of the package; users must copy `.env.example` to `.env` before `docker compose up`.
- Removed ignored local test payload artifacts (`actors.json` and `payment-event.json`) from this distributable archive.

**Verification:** Reviewed the Compose variable names against `.env.example` and application configuration. Docker Compose validation and full-stack startup were not run in this environment. Backend Maven tests, frontend tests, and the concurrency benchmark remain unexecuted here.
