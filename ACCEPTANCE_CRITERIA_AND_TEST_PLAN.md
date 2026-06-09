# Acceptance Criteria & Test Plan — Claims Management Application

> Scope: REST API (`/api/claims`), claim lifecycle, validation rules, real-time WebSocket
> fan-out, and the Angular claim-submission/list UI.
> Companion to [TEST_STRATEGY.md](TEST_STRATEGY.md). Where current behaviour deviates from the
> intended acceptance criterion, the related defect (Bug #1–#5) is flagged so the test doubles
> as a regression guard once fixed.

---

## 1. Domain Rules Reference

| Field | Type | Rule | Source |
|-------|------|------|--------|
| `policyNumber` | String | Required, non-blank | `@NotBlank` |
| `claimType` | String | Required, non-blank; UI restricts to `MEDICAL`, `PROPERTY`, `AUTO`, `LIABILITY` | `@NotBlank` / `CLAIM_TYPES` |
| `amount` | Number | Required; **must be > 0** (intended); 2-decimal money | `@NotNull` (+ `@Positive` once fixed) |
| `description` | String | Optional; max **1000** chars | `@Column(length = 1000)` |
| `status` | Enum | One of `PENDING`, `UNDER_REVIEW`, `APPROVED`, `REJECTED` | `ClaimStatus` |

**Intended status state machine:** `PENDING → UNDER_REVIEW → APPROVED | REJECTED`.
`APPROVED` and `REJECTED` are **terminal** — no transition out of them.

---

## 2. Acceptance Criteria (Given / When / Then)

### Feature: AC-1 — Submit a new claim (`POST /api/claims`)

| ID | Given | When | Then |
|----|-------|------|------|
| AC-1.1 | A valid claim payload (policy number, claim type, positive amount) | The claim is submitted | Respond `201 Created` with the persisted claim, `id` populated and `status = PENDING` |
| AC-1.2 | A new claim is persisted | Creation succeeds | A `CLAIM_SUBMITTED` event is published to the `claim-submitted` Kafka topic |
| AC-1.3 | `policyNumber` is missing or blank | The claim is submitted | Respond `400 Bad Request` with message "Policy number is required"; nothing persisted |
| AC-1.4 | `claimType` is missing or blank | The claim is submitted | Respond `400 Bad Request` with message "Claim type is required" |
| AC-1.5 | `amount` is null | The claim is submitted | Respond `400 Bad Request` with message "Amount is required" |
| AC-1.6 | `amount` ≤ 0 (zero or negative) | The claim is submitted | Respond `400 Bad Request`; claim **not** persisted *(currently fails — Bug #1)* |
| AC-1.7 | A monetary amount such as `100.10` | The claim is submitted and retrieved | The stored value equals `100.10` exactly *(at risk — `double` storage, Bug #1)* |

### Feature: AC-2 — Retrieve a single claim (`GET /api/claims/{id}`)

| ID | Given | When | Then |
|----|-------|------|------|
| AC-2.1 | A claim with `id = N` exists | `GET /api/claims/N` | Respond `200 OK` with the full claim body |
| AC-2.2 | No claim with `id = N` exists | `GET /api/claims/N` | Respond `404 Not Found` *(currently returns `200` + null body — Bug #3)* |
| AC-2.3 | `id` is non-numeric (e.g. `abc`) | `GET /api/claims/abc` | Respond `400 Bad Request` (path type mismatch) |

### Feature: AC-3 — List / filter / search claims (`GET /api/claims`)

| ID | Given | When | Then |
|----|-------|------|------|
| AC-3.1 | Claims exist | `GET /api/claims` | Respond `200 OK` with all claims |
| AC-3.2 | No claims exist | `GET /api/claims` | Respond `200 OK` with an empty array `[]` |
| AC-3.3 | `?status=APPROVED` | Filtered request | Respond `200 OK` with only `APPROVED` claims |
| AC-3.4 | `?status=BOGUS` (invalid enum) | Filtered request | Respond `400 Bad Request` *(currently 500 — `valueOf` throws uncaught)* |
| AC-3.5 | `?policyNumber=POL-1` | Search request | Respond `200 OK` with claims whose policy number contains `POL-1`, case-insensitive |
| AC-3.6 | `?policyNumber=nomatch` | Search request | Respond `200 OK` with empty array `[]` |

### Feature: AC-4 — Update claim status (`PATCH /api/claims/{id}/status`)

| ID | Given | When | Then |
|----|-------|------|------|
| AC-4.1 | A `PENDING` claim | `{"status":"UNDER_REVIEW"}` | Respond `200 OK`; status updated; `STATUS_UPDATED` event published |
| AC-4.2 | An `UNDER_REVIEW` claim | `{"status":"APPROVED"}` | Respond `200 OK`; status = `APPROVED` |
| AC-4.3 | Request body missing `status` key | Patch sent | Respond `400 Bad Request` |
| AC-4.4 | Invalid status value `{"status":"FOO"}` | Patch sent | Respond `400 Bad Request` |
| AC-4.5 | Claim `id` does not exist | Patch sent | Respond `400 Bad Request` (service throws `IllegalArgumentException`) |
| AC-4.6 | An `APPROVED` (terminal) claim | `{"status":"PENDING"}` | Respond `409 Conflict`; status unchanged *(currently allowed — Bug #2/#4)* |
| AC-4.7 | A `REJECTED` (terminal) claim | `{"status":"PENDING"}` | Respond `409 Conflict`; status unchanged *(currently allowed — Bug #2/#4)* |
| AC-4.8 | A `PENDING` claim | `{"status":"APPROVED"}` (skipping `UNDER_REVIEW`) | Respond `409 Conflict` (illegal jump) *(no guard today — Bug #2)* |

### Feature: AC-5 — Real-time updates (Kafka → WebSocket `/topic/claims`)

| ID | Given | When | Then |
|----|-------|------|------|
| AC-5.1 | A WebSocket client subscribed to `/topic/claims` | A `CLAIM_SUBMITTED` event arrives | Client receives the new-claim broadcast |
| AC-5.2 | A client subscribed to `/topic/claims/{id}` | Status changes to `APPROVED` or `REJECTED` | Client receives the update *(currently dropped — only `PENDING` forwarded, Bug #5)* |
| AC-5.3 | Status changes to `UNDER_REVIEW` | Event consumed | Client receives the update *(currently dropped — Bug #5)* |

### Feature: AC-6 — Claim submission form (Angular UI)

| ID | Given | When | Then |
|----|-------|------|------|
| AC-6.1 | The form is empty | Page loads | Submit button is **disabled** |
| AC-6.2 | All required fields valid (positive amount) | User completes form | Submit button **enabled**; on submit shows success then redirects to detail |
| AC-6.3 | A required field is left empty and blurred | Field touched | Inline `role="alert"` error shown; submit stays disabled |
| AC-6.4 | A negative amount typed directly into the number input | User submits | Form should block submission *(currently bypassable — Bug #1/#5)* |
| AC-6.5 | API returns an error | User submits | Error banner "Failed to submit claim. Please try again." shown; no redirect |

---

## 3. Test Plan — Positive, Negative & Boundary Scenarios

Legend: **P** = positive/happy path · **N** = negative · **B** = boundary value.

### 3.1 Claim Amount — Boundary Value Analysis

Intended valid range: `amount > 0` (i.e. minimum valid = `0.01`), money with 2 decimals.

| TC | Type | Input `amount` | Expected Result |
|----|------|----------------|-----------------|
| TC-AMT-01 | B (just below min) | `0.00` | `400` rejected — at/below zero invalid |
| TC-AMT-02 | B (min valid) | `0.01` | `201` accepted, stored as `0.01` |
| TC-AMT-03 | N | `-0.01` | `400` rejected *(Bug #1: currently accepted)* |
| TC-AMT-04 | N | `-100.00` | `400` rejected *(Bug #1)* |
| TC-AMT-05 | P (typical) | `100.10` | `201`; retrieved value exactly `100.10` *(precision risk — Bug #1)* |
| TC-AMT-06 | B (large) | `999999999.99` | `201` accepted (within double range) |
| TC-AMT-07 | B (precision) | `0.005` | Defined rounding/rejection rule applied (document expected) |
| TC-AMT-08 | N | `null` | `400` "Amount is required" |
| TC-AMT-09 | N | `"abc"` (non-numeric) | `400` JSON parse / type error |
| TC-AMT-10 | B (epsilon) | `0.001` | Below 1-cent precision — define reject vs round to `0.00` |

### 3.2 Policy Number — Boundary / Validation

| TC | Type | Input | Expected |
|----|------|-------|----------|
| TC-POL-01 | N | `""` (empty) | `400` "Policy number is required" |
| TC-POL-02 | N | `"   "` (whitespace only) | `400` (blank rejected by `@NotBlank`) |
| TC-POL-03 | N | `null` / field omitted | `400` |
| TC-POL-04 | B (min) | `"A"` (1 char) | `201` accepted (no min-length rule defined) |
| TC-POL-05 | P | `"POL-2024-00123"` | `201` accepted |
| TC-POL-06 | B (long) | 255-char string | Accepted unless a max-length is defined (recommend adding `@Size`) |
| TC-POL-07 | N (injection) | `"'; DROP TABLE claims;--"` | Stored as literal text (parameterised); no SQL execution |

### 3.3 Claim Type — Equivalence Partitioning

| TC | Type | Input | Expected |
|----|------|-------|----------|
| TC-TYP-01 | P | `MEDICAL` / `PROPERTY` / `AUTO` / `LIABILITY` | `201` accepted |
| TC-TYP-02 | N | `""` / null | `400` "Claim type is required" |
| TC-TYP-03 | N | `"medical"` (wrong case) | API accepts (free String) — UI only offers valid set; document expected backend behaviour |
| TC-TYP-04 | N | `"SPACE_TRAVEL"` (unknown) | API accepts today (no enum) — recommend constraining to known set |

### 3.4 Description — Boundary Value (max 1000)

| TC | Type | Input length | Expected |
|----|------|--------------|----------|
| TC-DSC-01 | P | omitted / `null` | `201` (optional field) |
| TC-DSC-02 | B (empty) | `0` chars | `201` accepted |
| TC-DSC-03 | B (max) | `1000` chars | `201` accepted, stored intact |
| TC-DSC-04 | B (over max) | `1001` chars | Rejected `400`, or DB truncation error — define & enforce with `@Size(max=1000)` |
| TC-DSC-05 | N | special chars / emoji / multi-byte | Stored and retrieved without corruption |

### 3.5 Claim ID Lookup — Boundary

| TC | Type | Input `id` | Expected |
|----|------|-----------|----------|
| TC-ID-01 | P | Existing id | `200` with body |
| TC-ID-02 | N | Non-existent id (e.g. `999999`) | `404` *(Bug #3: returns 200 + null)* |
| TC-ID-03 | B | `0` | `404` (no id 0) |
| TC-ID-04 | N | `-1` | `400`/`404` (negative id) |
| TC-ID-05 | N | `abc` (non-numeric) | `400` type mismatch |
| TC-ID-06 | B | `9223372036854775807` (Long.MAX) | `404` parsed but not found |
| TC-ID-07 | N | `9223372036854775808` (Long.MAX+1) | `400` overflow / parse error |

### 3.6 Status Transition — State Machine (positive + negative)

Valid: `PENDING → UNDER_REVIEW → APPROVED | REJECTED`.

| TC | Type | From → To | Expected |
|----|------|-----------|----------|
| TC-ST-01 | P | `PENDING → UNDER_REVIEW` | `200` allowed |
| TC-ST-02 | P | `UNDER_REVIEW → APPROVED` | `200` allowed |
| TC-ST-03 | P | `UNDER_REVIEW → REJECTED` | `200` allowed |
| TC-ST-04 | N | `PENDING → APPROVED` (skip review) | `409` rejected *(Bug #2: allowed today)* |
| TC-ST-05 | N | `APPROVED → PENDING` | `409` rejected *(Bug #2/#4)* |
| TC-ST-06 | N | `REJECTED → PENDING` | `409` rejected *(Bug #2/#4)* |
| TC-ST-07 | N | `APPROVED → REJECTED` | `409` (both terminal) |
| TC-ST-08 | N | Same-state `PENDING → PENDING` | `409` or no-op (define) |
| TC-ST-09 | N | Body missing `status` | `400` |
| TC-ST-10 | N | `status = "FOO"` | `400` |
| TC-ST-11 | N | id not found | `400` `IllegalArgumentException` |
| TC-ST-12 | N | lowercase `"approved"` | `200` (controller upper-cases) — confirm |

### 3.7 List & Filter

| TC | Type | Scenario | Expected |
|----|------|----------|----------|
| TC-LST-01 | P | List all | `200` + array |
| TC-LST-02 | B | Empty DB | `200` + `[]` |
| TC-LST-03 | P | `?status=PENDING` | only PENDING |
| TC-LST-04 | N | `?status=invalid` | `400` *(currently 500)* |
| TC-LST-05 | P | `?policyNumber=POL` case-insensitive partial | matching subset |
| TC-LST-06 | B | `?policyNumber=` (empty param) | define: all vs none |
| TC-LST-07 | N | both `policyNumber` & `status` set | policyNumber takes precedence (per controller order) — confirm intended |

### 3.8 Real-time WebSocket Fan-out

| TC | Type | Scenario | Expected |
|----|------|----------|----------|
| TC-WS-01 | P | New claim → `/topic/claims` | broadcast received |
| TC-WS-02 | N | Status → `APPROVED` | `/topic/claims/{id}` receives event *(Bug #5: dropped)* |
| TC-WS-03 | N | Status → `REJECTED` | received *(Bug #5: dropped)* |
| TC-WS-04 | N | Status → `UNDER_REVIEW` | received *(Bug #5: dropped)* |
| TC-WS-05 | P | Status → `PENDING` | received (only path that works today) |

### 3.9 UI Form (Angular)

| TC | Type | Scenario | Expected |
|----|------|----------|----------|
| TC-UI-01 | P | All fields valid | submit enabled → success → redirect |
| TC-UI-02 | B | empty form | submit disabled |
| TC-UI-03 | N | required field blank + touched | inline error, submit disabled |
| TC-UI-04 | B | amount `0.01` | accepted |
| TC-UI-05 | N | amount `-100` typed into number input | should block *(Bug #1/#5: bypassable)* |
| TC-UI-06 | B | amount `0` | blocked by `Validators.min(0.01)` |
| TC-UI-07 | N | API 500 on submit | error banner shown, no redirect |

---

## 4. Cross-Cutting / Non-Functional Checks

- **Idempotency / duplicates:** rapid double-submit of the same form — confirm intended dedup behaviour (currently creates two claims).
- **Concurrency:** two simultaneous status patches on one claim — last-write-wins vs optimistic lock (recommend `@Version`).
- **Payload limits:** oversized JSON body, malformed JSON → `400`, not `500`.
- **Content type:** non-JSON `Content-Type` → `415 Unsupported Media Type`.
- **Security smoke:** CORS `*` is wide open (`@CrossOrigin(origins = "*")`) — confirm acceptable for environment.
- **Kafka resilience:** broker unavailable on create — define behaviour (fail the request vs persist + retry publish).

---

## 5. Traceability — Bugs ↔ Test Cases

| Bug | Description | Covering test cases |
|-----|-------------|---------------------|
| #1 | No positive/`@Positive` amount validation; `double` precision | TC-AMT-01/03/04/05/07/10, TC-UI-05 |
| #2 | No status-transition guard (illegal jumps) | TC-ST-04/05/06/07/08 |
| #3 | `getClaimById` returns `200`+null instead of `404` | TC-ID-02 |
| #4 | Terminal states reversible | TC-ST-05/06 |
| #5 | WebSocket suppressed for non-PENDING | TC-WS-02/03/04 |

> Each "currently fails" expectation above is written against the **intended** acceptance
> criterion. Until the corresponding bug is fixed these cases are expected-to-fail (xfail) and
> serve as the regression gate once `@Positive`, a `StatusTransitionValidator`,
> `ClaimNotFoundException → 404`, and full WebSocket fan-out are implemented.

---

## 6. Proposed Rules for Open Cases (for BA / Dev confirmation)

These cases had no rule defined in code. Below is a **recommended** behaviour for each, with
rationale and the implementation hook. Confirm or override before the test cases are locked.

| # | Case | Recommended rule | Rationale | Implementation |
|---|------|------------------|-----------|----------------|
| R-1 | `amount` sub-cent precision — `0.005`, `0.001` (TC-AMT-07/10) | **Reject** any amount with more than 2 decimal places → `400`. Do **not** silently round. | Money must be exact; silent rounding hides client bugs and creates reconciliation drift. Insurance audit requires deterministic stored values. | Switch to `BigDecimal` + `@Digits(integer=12, fraction=2)`; combine with `@DecimalMin("0.01")`. |
| R-2 | `amount` upper bound (TC-AMT-06) | Cap at a configurable max (e.g. `9_999_999.99`) → `400` above it. | Prevents fat-finger / overflow claims and bounds downstream numeric fields. | `@DecimalMax("9999999.99")`. |
| R-3 | `claimType` unknown / wrong case (TC-TYP-03/04) | Restrict backend to the canonical set `{MEDICAL, PROPERTY, AUTO, LIABILITY}`, **case-sensitive uppercase**; reject others → `400`. | UI already constrains the set; backend must not trust the client. Avoids dirty enum-like data in reports. | Convert `claimType` to an enum, or `@Pattern`/custom validator; mirror `ClaimStatus`. |
| R-4 | `policyNumber` max length (TC-POL-06) | Max **50** chars; non-blank min **1**. Reject longer → `400`. | Aligns with typical policy-number formats and protects the DB column. | `@Size(min=1, max=50)` + `@Column(length=50)`. |
| R-5 | `description` over max (TC-DSC-04) | Reject at **1001+** chars with `400` (do not let the DB truncate). | Truncation silently loses claimant data and can throw a raw `500` at the persistence layer. | `@Size(max=1000)` on the request DTO so it's caught at the API boundary. |
| R-6 | Empty filter param `?policyNumber=` (TC-LST-06) | Treat empty/whitespace as "no filter" → return **all** claims (`200`). | A blank search box should not error; matches user intent of "no filter applied". | In controller: `if (policyNumber != null && !policyNumber.isBlank())`. |
| R-7 | Both `policyNumber` + `status` supplied (TC-LST-07) | Apply **both** (AND) filters rather than first-wins. | Current first-wins (policyNumber precedence) is surprising; combined filtering is the least-astonishing behaviour. | Add a repository query / `Specification` combining both; or document first-wins explicitly if AND is out of scope. |
| R-8 | Same-state transition `PENDING → PENDING` (TC-ST-08) | **No-op success** `200`, status unchanged, **no** `STATUS_UPDATED` event emitted. | Idempotent re-submission of the current state shouldn't error, but must not spam Kafka/WebSocket consumers. | In `updateClaimStatus`: short-circuit if `newStatus == claim.getStatus()`. |
| R-9 | Illegal transition response code (TC-ST-04..07) | **`409 Conflict`** with a body naming the attempted from→to. | `409` correctly signals a state conflict (vs `400` for malformed input); the message aids debugging. | `StatusTransitionValidator` with an `allowedTransitions` map → throw `InvalidTransitionException` mapped to `409`. |
| R-10 | Duplicate rapid submit (idempotency) | Out of scope for v1: **allow** duplicates, but log a warning when an identical (policyNumber + claimType + amount) claim is created within 60s. | True idempotency needs a client-supplied key; flagging is a cheap interim guard. | Optional `Idempotency-Key` header → unique constraint, as a follow-up. |
| R-11 | Concurrent status updates (TC §4) | **Optimistic locking**: second writer gets `409 Conflict`. | Prevents lost updates on a financial decision; last-write-wins is unsafe for status. | Add `@Version` to `Claim`; handle `OptimisticLockException` → `409`. |
| R-12 | Kafka broker down on create (TC §4) | **Persist the claim, return `201`**, and queue the event for retry (outbox/transactional). Do not fail the user request. | Claim capture must not depend on messaging availability; eventual delivery is acceptable for the broadcast. | Transactional outbox pattern, or at minimum a retry + dead-letter and a clear log. |
| R-13 | Malformed / oversized JSON, wrong content type (TC §4) | Malformed JSON → `400`; wrong `Content-Type` → `415`; body over configured max → `413`. | Standard HTTP semantics; never surface a raw `500` for client-side input errors. | `@ControllerAdvice` global exception handler mapping parse/limit exceptions. |

**Suggested next step:** route R-1, R-3, R-4, R-5, R-9, R-11 through a single global
`@ControllerAdvice` exception handler so validation and state-conflict errors return a
consistent error body (`timestamp`, `status`, `message`, `field`). That handler is itself worth
a small test suite (one case per mapped exception → expected HTTP code).
