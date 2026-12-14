# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Working rules

- Java 17, Spring Boot 3.1. Run `./gradlew test` before saying anything is done.
- Never change `.editorconfig` or `imposters/`.
- Keep it simple. No new libraries without asking me first.
- One small task at a time. Show me the plan before you code.
- Ask a question whenever there is any doubt. Never assume.
- Do not commit anything until I explicitly say so (working tree only for now).
- Design and task notes live in `docs/superpowers/` (gitignored, kept local): the spec `specs/2026-12-12-payment-gateway-design.md` and the plan `plans/2026-12-13-payment-gateway.md`.

## What this is

Checkout.com "Payment Gateway" solution: a Spring Boot (3.1.5, Java 17) REST API built on the challenge template. It validates card-payment requests, forwards them to the acquiring-bank simulator, stores the result, and exposes payments by id. The solution is **implemented** — see "Architecture".

## Commands

```bash
./gradlew build            # compile + run all tests
./gradlew test             # run all tests
./gradlew bootRun          # start the API on http://localhost:8090
docker compose up bank_simulator   # bank simulator (mountebank) on :8080, admin :2525
docker compose up --build          # whole stack: gateway (:8090) + simulator
./gradlew integrationTest          # integration tests vs the simulator (needs it running)

# run a single test class / method
./gradlew test --tests "com.checkout.payment.gateway.controller.PaymentsControllerGetTest"
./gradlew test --tests "*PaymentsControllerGetTest.knownPaymentReturns200WithSnakeCaseBody"
```

- API runs on port **8090**; Swagger UI at http://localhost:8090/swagger-ui/index.html; actuator health at `/actuator/health` and metrics at `/actuator/prometheus`.
- Bank simulator runs on port **8080** (Docker). The bank is called via a `RestTemplate` whose connect/read timeouts come from `BankProperties` (2s/5s), not the template's old hard-coded 10s.

## Architecture

Layered, grouped by role under `com.checkout.payment.gateway`:

- `controller/` — REST endpoints: `PaymentsController` (`POST /payments`, `GET /payments/{id}`). Thin; delegate to the service. (Health is served by Spring Boot Actuator at `/actuator/health`.)
- `service/` — `PaymentService` (orchestration: validate → bank → persist → outcome) and `PaymentMetrics` (Micrometer counter/timer).
- `client/` — acquiring-bank integration: `AcquiringBank` (port) + `SimulatorBankClient` (`RestTemplate` impl calling the simulator).
- `repository/` — `PaymentRepository` (port) + `InMemoryPaymentRepository` (**thread-safe** `ConcurrentHashMap<UUID, Payment>`; not a DB, lost on restart).
- `model/` — all data types: domain (`Payment`, `PaymentStatus`, `CardDetails`, `BankAuthorization`), API DTOs (`PaymentRequest`, `PaymentResponse`, `PaymentMapper`), bank wire DTOs (`BankPaymentRequest`, `BankPaymentResponse`), and the `Outcome` enum.
- `exception/` — `GlobalExceptionHandler` (`@RestControllerAdvice extends ResponseEntityExceptionHandler`, RFC 7807 `ProblemDetail`) + `PaymentNotFoundException` + `BankUnavailable/Timeout/Error` exceptions.
- `configuration/` — `@ConfigurationProperties` (`BankProperties`, `PaymentProperties`) and beans (`HttpClientConfig` RestTemplate with `BankProperties` timeouts, `ClockConfig`, `JacksonConfig` scalar-coercion rules).
- `validation/` — `@ValidExpiry` / `@SupportedCurrency` annotations and their validators.
- `filter/` — `RequestIdFilter` (request-id correlation via MDC).

Key behaviour: POST returns **201** for both Authorized and Declined; validation failure → **400** with `payment_status:"Rejected"`; bank failures → **502** (definite no-op) / **504** (unknown outcome) / **500** (bad request); nothing is persisted on a bank failure.

### Bank simulator contract (`imposters/bank_simulator.ejs`)

The simulator decides authorization by the **last digit of `card_number`** in the POST `/payments` body:

- odd (1,3,5,7,9) → `200 { authorized: true, authorization_code: <guid> }`
- even (2,4,6,8) → `200 { authorized: false, authorization_code: "" }`
- ends in `0` → `503`
- missing any of card_number/expiry_date/currency/amount/cvv → `400`

Do **not** edit `imposters/` or `.editorconfig` (per README; these keep submissions consistent).

## Replaced template classes

The original skeleton (`PaymentGatewayController`, `PaymentGatewayService`, `PaymentsRepository`,
`model/*`, `enums/PaymentStatus`, `exception/*`, `configuration/ApplicationConfiguration`) was
replaced by the packages above. Template bugs fixed along the way: `int` card fields dropping
leading zeros, CVV in `toString`, `%d/%d` (unpadded) expiry, storing the HTTP response object,
`@RestController("api")` (a bean name, not a path), and the singular `/payment` route.

## Conventions

- **Formatting is enforced by `.editorconfig`**: 2-space indent, LF line endings, 100-char max line, **no final newline**. Match it; don't reformat to other styles.
- Request/response field names are snake_case on the wire via one global Jackson setting (`spring.jackson.property-naming-strategy=SNAKE_CASE`) — do **not** add per-field `@JsonProperty`. The one exception is the bank DTOs, which pin `@JsonProperty` so the external contract can't break if the global setting changes.
- Tests: `@WebMvcTest` for the web slice (controllers/handler, service mocked, `@Import` `ClockConfig`/`JacksonConfig`/`TestMetricsConfig` + `@EnableConfigurationProperties(PaymentProperties)`), `MockRestServiceServer` for the bank client, plain unit tests for validators (direct instantiation with a fixed `Clock`), domain, and service. A separate `integrationTest` source set (`@SpringBootTest`) runs against the simulator and is excluded from `test`. Assert JSON with `jsonPath`; assert error lists with `hasItem` (order isn't guaranteed). Local JDK newer than Mockito's Byte Buddy is handled by `net.bytebuddy.experimental=true` in `build.gradle`.
- Observability: one shared `Outcome` enum names every terminal outcome; one PII-free `key=value` log line per outcome, correlated by `requestId` (MDC, on every line via `logging.pattern.level`). Metrics: `payments_outcome_total{outcome}` and `bank_request_duration_seconds{status}` at `/actuator/prometheus`.
