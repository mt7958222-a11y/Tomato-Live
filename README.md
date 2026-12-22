# Tomato Live
Run: `cp .env.example .env`, edit it, then `docker compose up --build`. API docs: http://localhost:8080/docs

Done: auth, eval actors, idempotent orders, state machine, signed payment webhook.
Next: rider locations, dispatch and offers, SSE tracking, AI support, race tests, simulator.

Assumptions (the brief does not specify these):
- Order body: `{"restaurant_id":1,"items":[{"name":"Pizza","quantity":1,"unit_price":25000}]}`; status body: `{"status":"ACCEPTED"}`.
- Money is in integer minor units. Item prices come from the client because there is no menu yet.
- Payment marks an order paid; the restaurant then accepts it.

## Frontend
http://localhost:5173 (Docker), or `cd frontend && npm install && npm run dev`.
Simulate payment: `python3 scripts/pay.py <order_id> <amount_in_paise>`.
