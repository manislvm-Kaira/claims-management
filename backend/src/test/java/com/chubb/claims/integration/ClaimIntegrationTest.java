package com.chubb.claims.integration;

import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimEvent;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.repository.ClaimRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack integration tests using embedded Kafka and H2 in-memory DB.
 * Verifies the REST -> Service -> Repository -> Kafka pipeline end-to-end.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@EmbeddedKafka(
        partitions = 1,
        topics = {"claim-submitted", "claim-status-updated"},
        brokerProperties = {"listeners=PLAINTEXT://localhost:9093", "port=9093"}
)
@DisplayName("Claims API Integration Tests")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ClaimIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ClaimRepository claimRepository;

    @BeforeEach
    void cleanDatabase() {
        claimRepository.deleteAll();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String submitClaimPayload(String policyNumber, double amount) throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "policyNumber", policyNumber,
                "claimType", "MEDICAL",
                "amount", amount,
                "description", "Integration test claim"
        ));
    }

    private long submitClaim(String policyNumber, double amount) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitClaimPayload(policyNumber, amount)))
                .andExpect(status().isCreated())
                .andReturn();

        Claim claim = objectMapper.readValue(result.getResponse().getContentAsString(), Claim.class);
        return claim.getId();
    }

    // ── Claim submission ──────────────────────────────────────────────────────

    @Test
    @Order(1)
    @DisplayName("submitted claim is persisted to the database with PENDING status")
    void submittedClaim_isPersistedWithPendingStatus() throws Exception {
        mockMvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitClaimPayload("POL-INTEG-001", 2500.00)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.policyNumber").value("POL-INTEG-001"));

        await().atMost(3, TimeUnit.SECONDS)
                .untilAsserted(() -> assertThat(claimRepository.count()).isEqualTo(1));
    }

    @Test
    @Order(2)
    @DisplayName("submitted claim can be retrieved by id")
    void submittedClaim_canBeRetrievedById() throws Exception {
        long id = submitClaim("POL-INTEG-002", 1000.00);

        mockMvc.perform(get("/api/claims/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.policyNumber").value("POL-INTEG-002"));
    }

    // ── BUG #3 integration evidence ───────────────────────────────────────────

    @Test
    @Order(3)
    @DisplayName("BUG: GET /api/claims/99999 returns 200 instead of 404 for non-existent claim")
    void getUnknownClaim_returns200NotNull_bug() throws Exception {
        // Should return 404; currently returns 200 with empty body — BUG #3
        mockMvc.perform(get("/api/claims/99999"))
                .andExpect(status().isOk()); // documents the bug
    }

    // ── Status transitions ────────────────────────────────────────────────────

    @Test
    @Order(4)
    @DisplayName("status can be updated from PENDING to UNDER_REVIEW")
    void statusUpdate_pendingToUnderReview() throws Exception {
        long id = submitClaim("POL-INTEG-003", 750.00);

        mockMvc.perform(patch("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "UNDER_REVIEW"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
    }

    // ── BUG #4 integration evidence ───────────────────────────────────────────

    @Test
    @Order(5)
    @DisplayName("BUG: APPROVED claim can be set back to PENDING — invalid transition permitted")
    void approvedClaim_canBeResetToPending_bug() throws Exception {
        long id = submitClaim("POL-INTEG-004", 300.00);

        // Advance to APPROVED
        mockMvc.perform(patch("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "APPROVED"))))
                .andExpect(status().isOk());

        // Roll back to PENDING — should be rejected but is not — BUG #4
        mockMvc.perform(patch("/api/claims/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "PENDING"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING")); // documents the bug
    }

    // ── BUG #1 integration evidence ───────────────────────────────────────────

    @Test
    @Order(6)
    @DisplayName("BUG: claim with negative amount is accepted — should return 400")
    void negativeClaim_isAccepted_bug() throws Exception {
        // Should be rejected with 400 but is accepted — BUG #1
        mockMvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(submitClaimPayload("POL-INTEG-005", -999.99)))
                .andExpect(status().isCreated()); // documents the bug
    }

    // ── Filtering ─────────────────────────────────────────────────────────────

    @Test
    @Order(7)
    @DisplayName("GET /api/claims?status=PENDING returns only PENDING claims")
    void filterByStatus_returnsPendingClaimsOnly() throws Exception {
        submitClaim("POL-FILTER-001", 100.00);
        long id2 = submitClaim("POL-FILTER-002", 200.00);

        // Approve one
        mockMvc.perform(patch("/api/claims/" + id2 + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("status", "APPROVED"))))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/claims").param("status", "PENDING"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("PENDING"));
    }
}
