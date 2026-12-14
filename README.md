# Payment Gateway

A Spring Boot payment gateway that validates card-payment requests, forwards them to the
acquiring-bank simulator, stores the result, and exposes payments by id.

## Requirements

- JDK 17
- Docker (for the bank simulator and the integration tests)

## Build, run, and test

```bash
./gradlew test                 # unit + web-slice tests (no Docker needed)
./gradlew bootRun              # start the API on http://localhost:8090
docker compose up bank_simulator   # start the bank simulator on :8080

# integration tests run against the real simulator, so start it first:
docker compose up -d bank_simulator
./gradlew integrationTest

# run the whole stack (gateway + simulator) in containers:
docker compose up --build
```

- API: `http://localhost:8090`
- Health: `GET http://localhost:8090/actuator/health` → `{"status":"UP"}`
- Metrics: `GET http://localhost:8090/actuator/prometheus`
- Swagger UI: `http://localhost:8090/swagger-ui/index.html`

> `imposters/` and `.editorconfig` are fixed by the challenge and are not modified.

## API

### `POST /payments`

Request (all fields required):

```json
{
  "card_number": "2222405343248877",
  "expiry_month": 12,
  "expiry_year": 2030,
  "currency": "GBP",
  "amount": 1050,
  "cvv": "123"
}
```

- `card_number`: string, 14–19 digits. Sent as a JSON **string**; a JSON number is rejected
  (coercion would drop leading zeros).
- `expiry_month`/`expiry_year`: the card must not be expired and must be within 20 years.
- `currency`: a supported ISO code (`GBP`, `USD`, `EUR`), configurable.
- `amount`: a positive integer in the currency's **minor units** (e.g. `1050` = £10.50).
- `cvv`: string, 3–4 digits.

Optional header: `Idempotency-Key` — retries with the same key return the original payment
instead of charging again (`409 Conflict` if the first attempt is still in flight).

Responses:

| Outcome | Status | Body |
|---|---|---|
| Authorized | `201 Created` + `Location: /payments/{id}` | `PaymentResponse`, `status: "Authorized"` |
| Declined | `201 Created` + `Location` | `PaymentResponse`, `status: "Declined"` |
| Rejected (validation) | `400 Bad Request` | `ProblemDetail`, `payment_status: "Rejected"`, `errors[]` |
| Duplicate key in flight | `409 Conflict` | `ProblemDetail` — same `Idempotency-Key` still processing |
| Bank unavailable (definite no-op) | `502 Bad Gateway` | `ProblemDetail` |
| Bank outcome unknown (timeout) | `504 Gateway Timeout` | `ProblemDetail` |
| Bank/our error | `500 Internal Server Error` | `ProblemDetail` |

`PaymentResponse`:

```json
{
  "id": "…",
  "status": "Authorized",
  "card_number_last_four": "8877",
  "expiry_month": 12,
  "expiry_year": 2030,
  "currency": "GBP",
  "amount": 1050
}
```

### `GET /payments/{id}`

`200 OK` with the `PaymentResponse` above, or `404 Not Found` (`ProblemDetail`) for an unknown
id, or `400` for a non-UUID id.

## Key design decisions and assumptions

- **Authorized and Declined both return `201`.** Both are *successful* processing outcomes —
  the gateway did its job and a record exists. Only a request the gateway refuses to process
  (validation failure) is a `4xx`. "Rejected" is therefore a response-only label, never a
  stored state: a stored `Payment` can only be `Authorized` or `Declined` (enforced in the
  domain type).
- **Snake_case on the wire** via one global Jackson setting, so DTOs stay idiomatic camelCase
  Java. The bank DTOs pin `@JsonProperty` so that external contract is immune to the setting.
- **No PII is stored, returned, or logged.** Only the last four digits are kept; the PAN, CVV,
  and the authorization code never appear in a response or a log line. `toString()` on the
  card/request types is PII-safe.
- **Differentiated bank failures, no automatic retry.** A definite non-event (couldn't connect,
  bank `503`) is `502`; an *unknown* outcome (read timeout, connection reset, unclassified
  `5xx`) is `504`. When the outcome is unknown the gateway persists **nothing**, so a client
  retry is a clean new attempt rather than a possible double charge. Retrying automatically on
  an unknown outcome is exactly what could double-charge, so it is deliberately not done.
- **No Luhn check.** It is not in the spec, and it would reject the simulator's test cards.
- **Configurable, not hard-coded.** Supported currencies and the bank base URL / timeouts are
  `@ConfigurationProperties` (`payments.*`, `bank.*`), changeable without touching code.

## Concurrency and idempotency

- The in-memory store is a `ConcurrentHashMap`, safe for concurrent requests. Each payment gets
  a server-generated UUID, so concurrent writes never collide.
- **`Idempotency-Key` is supported.** A client may send an optional `Idempotency-Key` header on
  `POST /payments`. The key is claimed atomically (`IdempotencyStore`) before the bank is
  called, so a retried request returns the original payment instead of charging the card twice.
  A retry while the first attempt is still in flight gets `409 Conflict`; a key whose attempt
  fails (e.g. a bank error) is released, so the retry is a clean fresh attempt. The store is
  in-memory, so keys are lost on restart, and it does not fingerprint the request body yet —
  reusing a key with a different payload replays the original payment (see below).
- Every request carries a correlation id: `RequestIdFilter` honours a well-formed inbound
  `X-Request-Id` (or generates one), puts it in the SLF4J MDC, and echoes it on the response.
  Every log line carries it, and one structured, PII-free line is logged per terminal outcome.

## Observability

- **Logs** — one `key=value` line per terminal outcome, all PII-free, all correlated by
  `requestId` (MDC, rendered on every line). Outcomes use one shared vocabulary (`Outcome`
  enum: `AUTHORIZED`, `DECLINED`, `REJECTED`, `BANK_UNAVAILABLE`, `UNKNOWN`, `BANK_ERROR`,
  `ERROR`) so logs and metrics line up. The acquiring-bank adapter logs bank HTTP status and
  latency; the service/handler log the business outcome.
- **Metrics** (Micrometer + Spring Boot Actuator, scraped at `/actuator/prometheus`):
  - `payments_outcome_total{outcome=…}` — a counter, one increment per terminal outcome.
  - `bank_request_duration_seconds{status=…}` — a timer over acquiring-bank calls.
- A future step is shipping the same events as **JSON** (one object per event) so a log
  aggregator indexes the fields directly rather than re-parsing text; the MDC correlation id
  already makes that a drop-in encoder change, not a code change.

## Failure behaviour in production

- Clock is injected, so expiry logic is testable and timezone-stable (UTC).
- Bank calls have bounded connect/read timeouts (`bank.connect-timeout`, `bank.read-timeout`).
- The store is in-memory: data is lost on restart (acceptable for the exercise; see below).

## What I'd improve next

1. **Durable, request-aware idempotency.** The `Idempotency-Key` store is in-memory; move it to
   the same datastore as payments (a unique constraint gives the guarantee across instances),
   add a TTL, and fingerprint the request body so reusing a key with a different payload returns
   `422` rather than replaying the original payment.
2. **A real datastore** (the repository is already a port — `PaymentRepository` — so this is a
   new adapter, not a rewrite) plus a **pending/reconciliation** state for the `504` unknown
   case, reconciled against the bank out of band.
3. **Authentication / authorisation** (API keys or mTLS) and per-merchant scoping.
4. **JSON structured logs** (e.g. `logstash-logback-encoder`) so a log aggregator indexes
   fields directly; the MDC correlation id is already in place.