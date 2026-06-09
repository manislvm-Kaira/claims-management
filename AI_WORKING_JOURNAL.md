# AI Working Journal

This log documents what I directed the AI to produce, what I accepted, what I challenged, and what I overrode — as required by the assessment brief.

---

## Session Log

### Step 1 — Architecture design
**Prompt:** Design a realistic Angular 17 + Spring Boot 3 + Kafka + WebSocket claims management application with intentional bugs for a QA assessment.

**AI output:** Proposed a three-tier architecture with five domain components (controller, service, repository, Kafka producer, Kafka consumer) and a claim lifecycle (`PENDING → UNDER_REVIEW → APPROVED | REJECTED`).

**Accepted:** Overall architecture, entity design, topic naming convention.

**Challenged / overrode:** AI initially proposed storing `amount` as `BigDecimal`. I directed it to use `double` instead — this is a realistic mistake (developers often reach for primitives for monetary values) and makes for a meaningful QA finding. Similarly, AI's initial `ClaimService` included status transition validation; I removed it to create BUG #4.

---

### Step 2 — Bug design (pre-test, code-review phase)

I directed the AI to embed five realistic bugs before writing any tests:

| Bug | What AI initially wrote | What I changed to | Reason |
|-----|------------------------|-------------------|--------|
| #1 Amount validation | `@Positive @NotNull Double amount` | Removed `@Positive` | More realistic — devs often forget the positive constraint |
| #2 Status transitions | Full state machine with guard | No guard at all | Meaningful business logic gap |
| #3 Null on missing claim | `orElseThrow(NotFoundException)` | `orElse(null)` + no null check in controller | Very common Java mistake; causes confusing 200 with null body |
| #4 WebSocket broadcast | Broadcast all statuses | Only broadcast `PENDING` | Subtle — the code "looks right" at a glance |
| #5 double vs BigDecimal | BigDecimal | double | Realistic monetary storage error |

**What I overrode:** AI suggested making BUG #3 a 500 NPE. I chose to return 200 with a null body instead — it's subtler and harder to catch without an explicit test.

---

### Step 3 — Unit tests (ClaimServiceTest)

**Accepted:** Test structure, `@Nested` grouping, use of `ArgumentCaptor` for entity mapping verification.

**Challenged:** AI's first draft used `verify(claimRepository, times(1)).save(any())` throughout. I directed it to use `ArgumentCaptor` in the field-mapping test instead — `times(1)` doesn't verify *what* was saved, only *that* it was.

**Challenged:** Initial bug-documenting tests had `// this should pass, it's a known bug` comments which were ambiguous. I directed clearer naming: `"BUG: accepts negative amount — should reject with validation error"` — names as specs, visible in test output.

**Overrode:** AI initially wrote the invalid-transition tests as `assertThatCode(() -> ...).doesNotThrowAnyException()`. I changed to asserting the returned status is what the bug produces — makes the test a better regression anchor (it will break when the bug is fixed).

---

### Step 4 — Controller tests (ClaimControllerTest, @WebMvcTest)

**Accepted:** `@WebMvcTest` slice, `MockMvc` approach, JSON path assertions.

**Challenged:** AI used `status().isOk()` to document BUG #3. I added a comment explaining *why* this is the bug assertion — without context, a future developer might assume it's the desired behaviour and not fix it.

**Overrode:** AI initially tested `GET /api/claims?policyNumber=POL` using `getClaimsByPolicyNumber`. I redirected it to `searchClaimsByPolicyNumber` to match the controller's actual call path (the controller uses `searchClaims`, not exact lookup).

---

### Step 5 — KafkaConsumerService unit test

**Accepted:** `@ParameterizedTest` with `@EnumSource` to test all non-PENDING statuses — elegant and DRY.

**Challenged:** AI's initial version used `verifyNoInteractions(messagingTemplate)` which would be too broad. I directed `verify(messagingTemplate, never()).convertAndSend(...)` to be precise about what's expected.

---

### Step 6 — Integration tests

**Accepted:** `@EmbeddedKafka` + H2 approach for speed; `@TestMethodOrder` for dependency sequencing.

**Challenged:** AI initially had each integration test create its own data without cleanup, causing test pollution. I added `@BeforeEach void cleanDatabase()` to ensure isolation.

**Overrode:** AI suggested Testcontainers with real PostgreSQL. For the sprint timeframe, EmbeddedKafka + H2 is the right trade-off. I noted in the test class comment that Testcontainers PostgreSQL would be the next step.

---

### Step 7 — Angular component tests

**Accepted:** `@testing-library/angular` approach, `userEvent` for realistic interaction simulation, `Subject` for WebSocket simulation.

**Challenged:** AI's initial `ClaimsListComponent` test used `fixture.componentInstance` directly — testing implementation detail. I redirected to pure Testing Library queries (`getByText`, `getByRole`) — tests the behaviour a user sees, not internal state.

**Challenged:** AI initially imported `screen` from `@testing-library/angular` directly. Corrected to the standard pattern: named imports from `@testing-library/angular` with `render`, and `screen`, `fireEvent` from `@testing-library/angular` re-exports.

---

### Step 8 — Playwright E2E tests

**Accepted:** Page Object pattern (`ClaimPage`), API-bypass helpers for test setup.

**Challenged:** AI's initial E2E tests set up state by navigating through the UI (filling forms before the test subject). I directed API helpers (`createClaimViaApi`, `updateStatusViaApi`) for setup — keeps tests focused on the single behaviour under test, not the journey to get there.

**Overrode:** AI suggested `page.waitForTimeout(2000)` for WebSocket assertions. I replaced with `expect(...).toBeVisible({ timeout: 5000 })` — Playwright's built-in retry is more reliable and surfaces timing issues earlier.

---

## Summary: Accept/Challenge/Override ratio

- Accepted ~60% of AI output (structure, test naming convention, tooling choices)
- Challenged ~30% (specificity of assertions, test isolation, query strategy)
- Overrode ~10% (bug design to make them realistic, a few assertion approaches)

Every test in this submission I can defend line-by-line.
