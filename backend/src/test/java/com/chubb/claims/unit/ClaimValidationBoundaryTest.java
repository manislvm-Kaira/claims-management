package com.chubb.claims.unit;

import com.chubb.claims.controller.ClaimController;
import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.service.ClaimService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Boundary-value and validation test stubs for the claim API.
 * Traceability: ACCEPTANCE_CRITERIA_AND_TEST_PLAN.md §3.1–3.5, §6.
 *
 * Tests asserting INTENDED behaviour that is not yet implemented are marked @Disabled
 * with the governing Bug/Rule id. Remove @Disabled once the validation/handler lands;
 * the assertion is already written against the target behaviour.
 */
@WebMvcTest(ClaimController.class)
@DisplayName("Claim API — Validation & Boundary Values")
class ClaimValidationBoundaryTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private ClaimService claimService;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private Claim claimFixture(Long id, ClaimStatus status) {
        return Claim.builder()
                .id(id).policyNumber("POL-001").claimType("MEDICAL").amount(1500.00)
                .status(status).submittedAt(LocalDateTime.now()).updatedAt(LocalDateTime.now())
                .build();
    }

    /** Mutable payload builder so individual fields can be overridden/removed per case. */
    private Map<String, Object> validPayload() {
        Map<String, Object> p = new HashMap<>();
        p.put("policyNumber", "POL-001");
        p.put("claimType", "MEDICAL");
        p.put("amount", 1500.00);
        p.put("description", "Hospital visit");
        return p;
    }

    private org.springframework.test.web.servlet.ResultActions postClaim(Map<String, Object> payload) throws Exception {
        when(claimService.createClaim(any())).thenReturn(claimFixture(1L, ClaimStatus.PENDING));
        return mockMvc.perform(post("/api/claims")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(payload)));
    }

    // ── §3.1 Amount — Boundary Value Analysis ───────────────────────────────────

    @Nested
    @DisplayName("amount boundaries (valid range: > 0, 2-decimal money)")
    class AmountBoundaries {

        @Test
        @DisplayName("TC-AMT-02: minimum valid amount 0.01 is accepted (201)")
        void minValidAmount_accepted() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("amount", 0.01);
            postClaim(p).andExpect(status().isCreated());
        }

        @Test
        @DisplayName("TC-AMT-08: null amount rejected (400)")
        void nullAmount_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.remove("amount");
            postClaim(p).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("TC-AMT-09: non-numeric amount rejected (400)")
        void nonNumericAmount_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("amount", "abc");
            postClaim(p).andExpect(status().isBadRequest());
        }

        @ParameterizedTest(name = "TC-AMT-01/03/04: amount {0} should be rejected (400)")
        @ValueSource(doubles = {0.00, -0.01, -100.00})
        @Disabled("Bug #1 / Rule R-1: no @Positive/@DecimalMin yet — amount<=0 currently persisted as 201")
        void nonPositiveAmount_rejected(double amount) throws Exception {
            Map<String, Object> p = validPayload();
            p.put("amount", amount);
            postClaim(p).andExpect(status().isBadRequest());
        }

        @ParameterizedTest(name = "TC-AMT-07/10: sub-cent precision {0} should be rejected (400)")
        @ValueSource(doubles = {0.005, 0.001})
        @Disabled("Rule R-1: enforce @Digits(fraction=2) once amount is BigDecimal")
        void subCentPrecision_rejected(double amount) throws Exception {
            Map<String, Object> p = validPayload();
            p.put("amount", amount);
            postClaim(p).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("TC-AMT-06: large amount within range accepted (201)")
        void largeAmount_accepted() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("amount", 999999.99);
            postClaim(p).andExpect(status().isCreated());
        }
    }

    // ── §3.2 Policy Number ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("policyNumber validation")
    class PolicyNumber {

        @Test
        @DisplayName("TC-POL-01: empty string rejected (400)")
        void empty_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("policyNumber", "");
            postClaim(p).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("TC-POL-02: whitespace-only rejected (400)")
        void whitespaceOnly_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("policyNumber", "   ");
            postClaim(p).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("TC-POL-04: single char accepted (no min-length rule)")
        void singleChar_accepted() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("policyNumber", "A");
            postClaim(p).andExpect(status().isCreated());
        }

        @Test
        @DisplayName("TC-POL-06: over-max length (51 chars) rejected (400)")
        @Disabled("Rule R-4: add @Size(max=50) to ClaimRequest.policyNumber")
        void overMaxLength_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("policyNumber", "A".repeat(51));
            postClaim(p).andExpect(status().isBadRequest());
        }
    }

    // ── §3.3 Claim Type ───────────────────────────────────────────────────────────

    @Nested
    @DisplayName("claimType validation")
    class ClaimType {

        @Test
        @DisplayName("TC-TYP-02: blank claimType rejected (400)")
        void blank_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("claimType", "");
            postClaim(p).andExpect(status().isBadRequest());
        }

        @ParameterizedTest(name = "TC-TYP-04: unknown/wrong-case type {0} should be rejected (400)")
        @ValueSource(strings = {"medical", "SPACE_TRAVEL", "Auto"})
        @Disabled("Rule R-3: constrain claimType to {MEDICAL,PROPERTY,AUTO,LIABILITY} (enum or @Pattern)")
        void unknownType_rejected(String type) throws Exception {
            Map<String, Object> p = validPayload();
            p.put("claimType", type);
            postClaim(p).andExpect(status().isBadRequest());
        }
    }

    // ── §3.4 Description — Boundary (max 1000) ─────────────────────────────────────

    @Nested
    @DisplayName("description boundaries (max 1000 chars)")
    class Description {

        @Test
        @DisplayName("TC-DSC-03: exactly 1000 chars accepted (201)")
        void atMax_accepted() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("description", "x".repeat(1000));
            postClaim(p).andExpect(status().isCreated());
        }

        @Test
        @DisplayName("TC-DSC-04: 1001 chars rejected at API boundary (400)")
        @Disabled("Rule R-5: add @Size(max=1000) to ClaimRequest.description to avoid DB truncation/500")
        void overMax_rejected() throws Exception {
            Map<String, Object> p = validPayload();
            p.put("description", "x".repeat(1001));
            postClaim(p).andExpect(status().isBadRequest());
        }
    }

    // ── §3.5 Claim ID lookup boundaries ────────────────────────────────────────────

    @Nested
    @DisplayName("GET /api/claims/{id} id boundaries")
    class IdLookup {

        @Test
        @DisplayName("TC-ID-05: non-numeric id rejected (400)")
        void nonNumericId_rejected() throws Exception {
            mockMvc.perform(get("/api/claims/abc")).andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("TC-ID-02: unknown id returns 404")
        @Disabled("Bug #3: getClaimById should throw ClaimNotFoundException (@ResponseStatus 404) instead of returning null")
        void unknownId_returns404() throws Exception {
            // Once fixed, getClaimById throws ClaimNotFoundException -> Spring maps to 404 via @ResponseStatus.
            when(claimService.getClaimById(999999L))
                    .thenThrow(new com.chubb.claims.exception.ClaimNotFoundException(999999L));
            mockMvc.perform(get("/api/claims/999999")).andExpect(status().isNotFound());
        }
    }

    // ── §3.7 List & filter ─────────────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /api/claims filter boundaries")
    class ListFilter {

        @Test
        @DisplayName("TC-LST-04: invalid status enum value returns 400 (not 500)")
        @Disabled("AC-3.4 / Rule R-13: wrap ClaimStatus.valueOf — currently throws uncaught -> 500")
        void invalidStatus_returns400() throws Exception {
            mockMvc.perform(get("/api/claims").param("status", "BOGUS"))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("TC-LST-06: blank policyNumber param treated as no filter -> all claims")
        @Disabled("Rule R-6: guard policyNumber != null && !isBlank() before search")
        void blankPolicyNumber_returnsAll() throws Exception {
            when(claimService.getAllClaims()).thenReturn(java.util.List.of(claimFixture(1L, ClaimStatus.PENDING)));
            mockMvc.perform(get("/api/claims").param("policyNumber", ""))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(1));
        }
    }
}
