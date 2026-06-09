package com.chubb.claims.unit;

import com.chubb.claims.controller.ClaimController;
import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.service.ClaimService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ClaimController.class)
@DisplayName("ClaimController (Web Layer)")
class ClaimControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ClaimService claimService;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private Claim claimFixture(Long id, ClaimStatus status) {
        return Claim.builder()
                .id(id)
                .policyNumber("POL-001")
                .claimType("MEDICAL")
                .amount(1500.00)
                .status(status)
                .submittedAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();
    }

    private String createClaimPayload() throws Exception {
        return objectMapper.writeValueAsString(Map.of(
                "policyNumber", "POL-001",
                "claimType", "MEDICAL",
                "amount", 1500.00,
                "description", "Hospital visit"
        ));
    }

    // ── POST /api/claims ──────────────────────────────────────────────────────

    @Nested
    @DisplayName("POST /api/claims")
    class CreateClaim {

        @Test
        @DisplayName("returns 201 with created claim on valid request")
        void returns201_onValidRequest() throws Exception {
            when(claimService.createClaim(any())).thenReturn(claimFixture(1L, ClaimStatus.PENDING));

            mockMvc.perform(post("/api/claims")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createClaimPayload()))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(1))
                    .andExpect(jsonPath("$.status").value("PENDING"));
        }

        @Test
        @DisplayName("returns 400 when policyNumber is missing")
        void returns400_whenPolicyNumberMissing() throws Exception {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "claimType", "MEDICAL",
                    "amount", 500.00
            ));

            mockMvc.perform(post("/api/claims")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("returns 400 when amount is missing")
        void returns400_whenAmountMissing() throws Exception {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "policyNumber", "POL-001",
                    "claimType", "MEDICAL"
            ));

            mockMvc.perform(post("/api/claims")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest());
        }
    }

    // ── GET /api/claims ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /api/claims")
    class GetAllClaims {

        @Test
        @DisplayName("returns 200 with list of claims")
        void returns200_withClaimsList() throws Exception {
            when(claimService.getAllClaims()).thenReturn(List.of(
                    claimFixture(1L, ClaimStatus.PENDING),
                    claimFixture(2L, ClaimStatus.APPROVED)
            ));

            mockMvc.perform(get("/api/claims"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2));
        }

        @Test
        @DisplayName("filters by status when status param provided")
        void filtersByStatus_whenParamPresent() throws Exception {
            when(claimService.getClaimsByStatus(ClaimStatus.APPROVED))
                    .thenReturn(List.of(claimFixture(2L, ClaimStatus.APPROVED)));

            mockMvc.perform(get("/api/claims").param("status", "APPROVED"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].status").value("APPROVED"));
        }
    }

    // ── GET /api/claims/{id} ──────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /api/claims/{id}")
    class GetClaimById {

        @Test
        @DisplayName("returns 200 with claim when it exists")
        void returns200_forExistingClaim() throws Exception {
            when(claimService.getClaimById(1L)).thenReturn(claimFixture(1L, ClaimStatus.PENDING));

            mockMvc.perform(get("/api/claims/1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(1));
        }

        // ── BUG #3 EXPOSED ────────────────────────────────────────────────────
        @Test
        @DisplayName("BUG: returns 200 with empty body for unknown claim — should be 404")
        void returns200WithNullBody_forUnknownClaim_bug() throws Exception {
            when(claimService.getClaimById(999L)).thenReturn(null);

            // This should be 404 but the controller returns 200 with null body — BUG #3
            mockMvc.perform(get("/api/claims/999"))
                    .andExpect(status().isOk()); // documents the bug
        }
    }

    // ── PATCH /api/claims/{id}/status ─────────────────────────────────────────

    @Nested
    @DisplayName("PATCH /api/claims/{id}/status")
    class UpdateStatus {

        @Test
        @DisplayName("returns 200 with updated claim on valid status transition")
        void returns200_onValidTransition() throws Exception {
            when(claimService.updateClaimStatus(1L, ClaimStatus.UNDER_REVIEW))
                    .thenReturn(claimFixture(1L, ClaimStatus.UNDER_REVIEW));

            String payload = objectMapper.writeValueAsString(Map.of("status", "UNDER_REVIEW"));

            mockMvc.perform(patch("/api/claims/1/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UNDER_REVIEW"));
        }

        @Test
        @DisplayName("returns 400 when status field is missing from body")
        void returns400_whenStatusMissing() throws Exception {
            mockMvc.perform(patch("/api/claims/1/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("returns 400 for unrecognised status value")
        void returns400_forUnknownStatus() throws Exception {
            String payload = objectMapper.writeValueAsString(Map.of("status", "FLYING"));

            mockMvc.perform(patch("/api/claims/1/status")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest());
        }
    }
}
