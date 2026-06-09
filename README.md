# Claims Management Application — QA Assessment

## Quick Start

### Prerequisites
- Docker / Docker Compose
- Node.js 18+
- Java 17+
- Maven 3.9+

### Run the full stack
```bash
docker-compose up -d
```

Services start at:
- Frontend: http://localhost:4200
- Backend API: http://localhost:8080/api/claims
- WebSocket: ws://localhost:8080/ws

---

## Running Tests

### Backend unit + integration tests
```bash
cd backend
mvn test
```

Runs:
- `ClaimServiceTest` — service business logic
- `ClaimControllerTest` — web layer (MockMvc)
- `KafkaConsumerServiceTest` — WebSocket fan-out logic
- `ClaimIntegrationTest` — full stack with EmbeddedKafka + H2

### Frontend component tests
```bash
cd frontend
npm install
npm test
```

Runs Jest with `@testing-library/angular` for:
- `ClaimsListComponent` — list rendering, filtering, real-time updates
- `ClaimFormComponent` — validation, submission flows

### E2E tests (requires running stack)
```bash
cd e2e
npm install
npx playwright install chromium
npm test
```

---

## Known Bugs (discovered during assessment)

See `TEST_STRATEGY.md` for full details. Summary:

| # | Bug | Location |
|---|-----|----------|
| 1 | Negative claim amounts accepted | `ClaimRequest`, `ClaimService` |
| 2 | Invalid status transitions permitted (APPROVED → PENDING) | `ClaimService.updateClaimStatus` |
| 3 | Unknown claim ID returns 200 null instead of 404 | `ClaimController.getClaimById` |
| 4 | WebSocket updates suppressed for APPROVED/REJECTED | `KafkaConsumerService` |
| 5 | `amount` stored as `double` (precision issues) | `Claim` entity |

Each bug has a dedicated failing test that documents the current (broken) behaviour and will become a regression guard once fixed.

---

## Project Structure

```
claims-management/
├── docker-compose.yml
├── README.md
├── TEST_STRATEGY.md          ← risk assessment, coverage decisions, bugs found
├── AI_WORKING_JOURNAL.md     ← AI collaboration log
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/chubb/claims/
│       │   ├── controller/ClaimController.java
│       │   ├── service/ClaimService.java
│       │   ├── service/KafkaProducerService.java
│       │   ├── service/KafkaConsumerService.java
│       │   ├── model/Claim.java, ClaimStatus.java, ClaimEvent.java, ClaimRequest.java
│       │   ├── repository/ClaimRepository.java
│       │   └── config/WebSocketConfig.java
│       └── test/java/com/chubb/claims/
│           ├── unit/ClaimServiceTest.java
│           ├── unit/ClaimControllerTest.java
│           ├── unit/KafkaConsumerServiceTest.java
│           └── integration/ClaimIntegrationTest.java
├── frontend/
│   ├── package.json
│   ├── jest.config.js
│   └── src/app/
│       ├── models/claim.model.ts
│       ├── services/claims.service.ts
│       └── components/
│           ├── claims-list/claims-list.component.ts + .spec.ts
│           └── claim-form/claim-form.component.ts + .spec.ts
└── e2e/
    ├── playwright.config.ts
    └── tests/
        ├── helpers/claim.page.ts   ← Page Object
        └── claims.spec.ts
```
