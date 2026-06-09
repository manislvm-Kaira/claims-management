package com.chubb.claims.unit;

import com.chubb.claims.exception.InvalidTransitionException;
import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.repository.ClaimRepository;
import com.chubb.claims.service.ClaimService;
import com.chubb.claims.service.KafkaProducerService;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * State-machine test stubs for claim status transitions.
 * Intended machine: PENDING -> UNDER_REVIEW -> APPROVED | REJECTED (APPROVED/REJECTED terminal).
 * Traceability: ACCEPTANCE_CRITERIA_AND_TEST_PLAN.md §3.6, AC-4, Bug #2/#4, Rule R-8/R-9.
 *
 * Negative cases are @Disabled until a StatusTransitionValidator + InvalidTransitionException(409)
 * exist. The assertions express the TARGET behaviour, not the current permissive behaviour.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClaimService — Status Transition State Machine")
class StatusTransitionStateMachineTest {

    @Mock
    private ClaimRepository claimRepository;

    @Mock
    private KafkaProducerService kafkaProducerService;

    @InjectMocks
    private ClaimService claimService;

    private Claim claimInState(ClaimStatus status) {
        return Claim.builder()
                .id(1L).policyNumber("POL-001").claimType("MEDICAL").amount(1500.00)
                .status(status).build();
    }

    private void givenClaimInState(ClaimStatus status) {
        when(claimRepository.findById(1L)).thenReturn(Optional.of(claimInState(status)));
        lenient().when(claimRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    // ── Positive: legal transitions ─────────────────────────────────────────────

    @Nested
    @DisplayName("legal transitions")
    class LegalTransitions {

        @ParameterizedTest(name = "TC-ST-01/02/03: {0} -> {1} is allowed")
        @CsvSource({
                "PENDING,      UNDER_REVIEW",
                "UNDER_REVIEW, APPROVED",
                "UNDER_REVIEW, REJECTED"
        })
        void allowsLegalTransition(ClaimStatus from, ClaimStatus to) {
            givenClaimInState(from);

            Claim result = claimService.updateClaimStatus(1L, to);

            assertThat(result.getStatus()).isEqualTo(to);
            verify(kafkaProducerService).publishStatusUpdated(any());
        }
    }

    // ── Negative: illegal transitions (target = reject, 409) ─────────────────────

    @Nested
    @DisplayName("illegal transitions (should be rejected)")
    class IllegalTransitions {

        @ParameterizedTest(name = "TC-ST-04/05/06/07: {0} -> {1} should be rejected")
        @CsvSource({
                "PENDING,  APPROVED",   // skips UNDER_REVIEW
                "APPROVED, PENDING",    // terminal reversal
                "REJECTED, PENDING",    // terminal reversal
                "APPROVED, REJECTED"    // terminal -> terminal
        })
        @Disabled("Bug #2/#4 / Rule R-9: wire StatusTransitionValidator into ClaimService.updateClaimStatus")
        void rejectsIllegalTransition(ClaimStatus from, ClaimStatus to) {
            givenClaimInState(from);

            assertThatThrownBy(() -> claimService.updateClaimStatus(1L, to))
                    .isInstanceOf(InvalidTransitionException.class);

            verify(kafkaProducerService, never()).publishStatusUpdated(any());
        }
    }

    // ── Same-state transition (Rule R-8: no-op, no event) ────────────────────────

    @Nested
    @DisplayName("same-state transition")
    class SameState {

        @Test
        @DisplayName("TC-ST-08: PENDING -> PENDING is a no-op and emits no event")
        @Disabled("Rule R-8: short-circuit when newStatus == current status")
        void sameState_isNoOp_noEvent() {
            givenClaimInState(ClaimStatus.PENDING);

            Claim result = claimService.updateClaimStatus(1L, ClaimStatus.PENDING);

            assertThat(result.getStatus()).isEqualTo(ClaimStatus.PENDING);
            verify(kafkaProducerService, never()).publishStatusUpdated(any());
        }
    }

    // ── Unknown claim id (works today — AC-4.5) ──────────────────────────────────

    @Test
    @DisplayName("TC-ST-11: unknown claim id throws IllegalArgumentException")
    void unknownId_throws() {
        when(claimRepository.findById(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> claimService.updateClaimStatus(999L, ClaimStatus.APPROVED))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("999");
    }
}
