# Tomato Live

Tomato Live is a Java 21 / Spring Boot backend with a React 18 frontend. The stack uses PostgreSQL (Flyway migrations), Redis for rider location/geospatial lookup, RabbitMQ for asynchronous dispatch, and Docker Compose for local deployment.

## Run locally with Docker

1. Copy `.env.example` to `.env` and set local secrets. The example includes matching local RabbitMQ credentials so the stack can start without additional configuration. Replace the placeholder JWT and webhook secrets before real use. Do not commit `.env`.
2. From the project root, run:

   ```bash
   docker compose up -d --build
   ```

3. Open the frontend at <http://localhost:3000> and API documentation at <http://localhost:8080/docs>.
4. Check services with `docker compose ps`.

The compose file maps PostgreSQL to host port `5433` (container port `5432`), Redis to its configured host port, backend to `8080`, and frontend to `3000`.

## Main capabilities

- JWT authentication and role-based authorization.
- Idempotent order creation and validated order-state transitions.
- Signed, timestamp-checked, idempotent payment webhook processing.
- Redis GEO rider location storage and online/offline checks.
- Asynchronous rider dispatch, delivery offers, retry handling and capacity checks.
- Customer live tracking over REST/SSE and rider GPS updates.
- Swagger/OpenAPI documentation at `/docs`.
- Customer AI support at `POST /api/support/ask`.

## AI customer support

Customers can open **AI Customer Support** on the Orders page, select one of their orders, and ask a question. The backend scopes the order query to both the requested order ID and the authenticated customer's ID. It passes only verified order facts to the configured language model and instructs the model not to invent rider location or ETA. If the provider is not configured or unavailable, a conservative response is generated from the verified order record.

Optional Groq configuration in local `.env`:

```dotenv
GROQ_API_KEY=your-groq-api-key
GROQ_MODEL=llama-3.3-70b-versatile
```

Without an API key, the endpoint remains available in `GROUNDED_FALLBACK` mode. The response `source` field identifies `GROQ_AI` or `GROUNDED_FALLBACK`. Never commit a real API key.

Example request:

```http
POST /api/support/ask
Authorization: Bearer <customer-jwt>
Content-Type: application/json

{
  "order_id": 123,
  "question": "Where is my delivery?"
}
```

Only the owning customer can query an order. Other roles receive `403`; an order not owned by the caller is returned as `404`.

## Tests

Backend unit and integration verification (run from `backend`, with PostgreSQL and Redis available for integration tests):

```bash
mvn clean verify
```

Surefire runs the regular unit tests. Maven Failsafe runs `*IT` integration tests, including the 100-rider / 300-order dispatch concurrency test. The concurrency test must complete successfully before claiming that scenario has passed. It does not by itself establish a sustained 50,000-orders/day production capacity benchmark.

Frontend tests and production build (run from `frontend`):

```bash
npm ci
npm test
npm run build
```

## Payment simulation

The helper script can create a signed test payment event when run with the configured local webhook secret:

```bash
python scripts/pay.py <order_id> <amount_in_paise>
```

## Security and submission notes

- Keep `.env`, API keys, JWT secrets and webhook secrets out of Git and submission archives.
- Use `.env.example` as a template and replace all development secrets before deployment.
- Run the full test commands above on the target machine and retain their actual output as evaluation evidence.

## Live tracking and ETA notes

- Customer tracking is available through `GET /api/orders/{id}/tracking`.
- Live updates are streamed through `GET /api/orders/{id}/tracking/stream` using Server-Sent Events (SSE).
- Rider location freshness is determined by the Redis last-seen key; riders are considered offline after 60 seconds without a location update.
- ETA is an estimate, not a navigation-grade prediction. It uses Haversine straight-line distance, a 1.3 road-distance multiplier, and an assumed average speed of 20 km/h. ETA is omitted when the rider location or delivery destination coordinates are unavailable.
- The SSE stream sends an update every two seconds and closes when an order is delivered or cancelled, or when the client disconnects.

### Tracking verification

Run the backend test suite with `mvn test`. The tracking controller tests cover ownership authorization, offline riders, missing coordinates, distance calculation, and ETA generation. Run the integration suite with `mvn verify` where the required PostgreSQL and Redis test services are available.
