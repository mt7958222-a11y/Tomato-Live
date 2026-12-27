# Tomato Live — Final submission checklist

## Included in this package

- Spring Boot 3.3.5 / Java 21 backend source.
- React 18 / Vite frontend source.
- PostgreSQL schema migrations, Redis and RabbitMQ configuration.
- Docker Compose deployment files.
- JWT authentication, order APIs, dispatch/offers, rider location and SSE tracking.
- Payment webhook handling and customer AI support endpoint/UI.
- Backend and frontend test sources.
- Maven Failsafe configuration for `*IT` integration tests.
- README setup, API, AI configuration and test instructions.

## Before submission: run on the development machine

1. Copy `.env.example` to `.env` and replace the placeholder JWT and webhook secrets. Add a Groq API key only if live Groq responses are desired; grounded fallback works without it.
2. From the project root, run `docker compose up -d --build` and confirm all services are healthy with `docker compose ps`.
3. From `backend`, run `mvn clean verify`. This must complete successfully; it includes the Failsafe integration tests, including `DispatchConcurrencyIT`.
4. From `frontend`, run `npm ci`, `npm test`, and `npm run build`.
5. Manually verify customer/rider flows, customer order ownership, SSE tracking, payment webhook invalid/replay cases, and AI support fallback/provider behavior.
6. Save the actual command output and screenshots/logs as evaluation evidence.

## Verification honesty

This package was structurally checked and its ZIP archive integrity was verified. The current packaging environment did not have Maven or Docker available, and the uploaded `node_modules` contained platform-specific binaries. Therefore backend tests, frontend tests/build, Docker startup, and the live 300-order concurrency benchmark are **not certified as passing by this packaging run**. Run the commands above on the Windows development machine before submission.

## GitHub update

Extract this ZIP into a separate folder first. Compare it with the existing working tree, then copy the updated project files into the existing repository while preserving the repository's `.git` directory and local `.env`. Review `git status` and the diff before committing. Do not commit `.env` or API credentials.
