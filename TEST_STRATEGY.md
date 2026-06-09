m# Test Strategy — Claims Management Application

## 1. Application Overview

A three-tier insurance claims management system:
- **Angular 17** frontend (standalone components, reactive forms, WebSocket via STOMP/SockJS)
- **Spring Boot 3** backend (REST API, JPA/PostgreSQL, Kafka producer + consumer)
- **Kafka** messaging (two topics: `claim-submitted`, `claim-status-updated`)
- **WebSocket** for real-time claim status updates pushed to the browser

---

## 2. Risk Assessment

### Highest-risk areas (in priority order)

**1. Status transition logic (ClaimService.updateClaimStatus)**
Why: No state machine or guard. A REJECTED or APPROVED claim can freely revert to PENDING. This is a financial data integrity issue — once a claim decision is made, it must be immutable unless explicitly reviewed. Silent reversal could expose the business to fraud or audit failures.

**2. Claim amount validation**
Why: No `@Positive` or `@DecimalMin` constraint on `ClaimRequest.amount` or the `Claim` entity. The API accepts negative values and persists them. On top of that, `amount` is typed as `double` rather than `BigDecimal` — a classic monetary precision error (e.g. 100.10 stored as 100.09999999...).

**3. Null-return on unknown claim ID (ClaimController.getClaimById)**
Why: `ClaimService.getClaimById` returns `null` when the ID doesn't exist. The controller wraps it in `ResponseEntity.ok(null)` — caller receives HTTP 200 with an empty body. Any downstream system treating 200 as success will misinterpret the result. Proper fix: throw a `ClaimNotFoundException` mapped to 404.

**4. WebSocket fan-out gap (KafkaConsumerService.handleStatusUpdated)**
Why: The consumer only forwards events to the WebSocket broker if `newStatus == PENDING`. APPROVED and REJECTED status changes are silently discarded. The UI will never receive real-time updates for terminal states — the most important states a claimant cares about.

**5. Integration points: Kafka topic fanout**
Why: Kafka consumer and producer are loosely coupled. Any mismatch in topic names, serialiser configuration, or consumer group offset policy can cause silent data loss. This is an operational risk that is invisible without integration-level tests.

---

## 3. Bugs Found During Code Review

| # | Location | Description | Severity |
|---|----------|-------------|----------|
| 1 | `ClaimRequest`, `ClaimService` | No validation that `amount > 0`; accepts negative values; `double` instead of `BigDecimal` | High |
| 2 | `ClaimService.updateClaimStatus` | No state-transition guards; terminal states can be reversed | High |
| 3 | `ClaimController.getClaimById` | Returns HTTP 200 with null body instead of 404 for unknown IDs | Medium |
| 4 | `KafkaConsumerService.handleStatusUpdated` | WebSocket broadcast silently suppressed for APPROVED and REJECTED statuses | Medium |
| 5 | `ClaimFormComponent` | Angular form `Validators.min(0.01)` is present but the raw HTML `type="number"` allows negative values to bypass reactive form constraints when typed directly | Low |

---

## 4. What I Chose to Test and Why

### Component tests (Angular — `@testing-library/angular` + Jest)

**ClaimsListComponent:**
- Load/empty/error states — catches the most common UI regressions
- Status filter interaction — verifies the service is called with the right param
- Real-time WebSocket update — the core value proposition; easy to regress silently
- Accessibility assertions (table label, link presence)

**ClaimFormComponent:**
- All required field validations — prevents form bypass
- Submit-button disabled state lifecycle — UX regression guard
- Success and error submission paths
- Bug #1 documented as a test

**What I left out from frontend:** `ClaimDetailComponent` (similar pattern to list; ran out of time), `ClaimsService` unit tests (HTTP client is well-tested by the Angular team; I tested its consumers instead).

### Unit tests (Spring Boot — JUnit 5 + Mockito)

**ClaimServiceTest:**
- `createClaim` — field mapping, event publishing, bug #1 documented
- `getClaimById` — happy path and null-return bug #3 documented
- `updateClaimStatus` — happy path, throws for missing claim, bugs #4 documented (x2 invalid transitions)

**ClaimControllerTest (WebMvcTest):**
- POST/GET/PATCH happy paths with JSON assertions
- Validation rejection (missing fields, bad status value)
- Bug #3 documented at the controller layer

**KafkaConsumerServiceTest:**
- Confirms broadcast on `CLAIM_SUBMITTED`
- Bug #5 documented as parameterised test across `APPROVED`, `REJECTED`, `UNDER_REVIEW`

**What I left out from backend:** `KafkaProducerService` unit test (trivial delegation to `KafkaTemplate`; covered implicitly by integration test), Repository layer (Spring Data contract; own dedicated integration test would use Testcontainers).

### Integration tests (Spring Boot Test + EmbeddedKafka + H2)

Full REST → Service → DB + Kafka pipeline:
- Submit → persist → retrieve
- Status filter query correctness
- All 4 bugs evidenced at the integration level

### E2E tests (Playwright)

- List page heading/links
- Filter by status across real API
- Form submit and redirect
- Field-level validation visibility
- All bugs evidenced at browser level (bugs #1, #3, #5 each have a dedicated E2E test)
- Page Object (`ClaimPage`) shared across all tests — no duplicated selectors

**What I left out from E2E:** Visual regression (Storybook/Chromatic — too much setup time for the session), load testing (K6 — noted as a next step below).

---

## 5. What I Would Do With More Time

1. **Fix the bugs and add regression tests** — most importantly bugs #1 and #2; add `@Positive` validation and a `StatusTransitionValidator` with an `allowedTransitions` map.
2. **K6 load test** — target the `POST /api/claims` and `GET /api/claims` endpoints, validate behaviour at ~200 RPS, check for Kafka consumer lag under load.
3. **Testcontainers for full PostgreSQL integration** — replace H2 with real Postgres to catch dialect differences (e.g. `LIKE` case sensitivity).
4. **ClaimDetailComponent tests** — WebSocket subscription lifecycle, unsubscribe on destroy.
5. **Contract tests (Pact)** — Angular ↔ Spring Boot consumer-driven contract to catch API shape drift early.
6. **`ClaimsService` unit tests** — mock `HttpClient` and verify request construction, error mapping.
7. **CI pipeline** — GitHub Actions workflow: unit → integration → E2E (against Docker Compose stack) → coverage gate.

---

## 6. Engineering Principles Applied

- **DRY:** Shared fixtures (`claimFixture`, `validRequest`, `ClaimPage` page object) used across all test layers. No copy-pasted setup.
- **SOLID:** Each test has a single assertion focus. `ClaimPage` encapsulates all locator logic; tests call intent-named methods, not raw selectors.
- **Clean Code:** Test names read as specifications (`"BUG: accepts negative amount — should reject with validation error"`). No magic strings — claim types, statuses, and amounts are named variables or fixtures.
