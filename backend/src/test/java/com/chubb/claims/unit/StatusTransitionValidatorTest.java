package com.chubb.claims.unit;

import com.chubb.claims.exception.InvalidTransitionException;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.service.StatusTransitionValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for the lifecycle state machine in isolation.
 * Unlike the ClaimService transition stubs (which are @Disabled until the validator is wired in),
 * these run TODAY against StatusTransitionValidator directly.
 * Traceability: ACCEPTANCE_CRITERIA_AND_TEST_PLAN.md §3.6, Rule R-8/R-9.
 */
@DisplayName("StatusTransitionValidator")
class StatusTransitionValidatorTest {

    private final StatusTransitionValidator validator = new StatusTransitionValidator();

    @Nested
    @DisplayName("isAllowed()")
    class IsAllowed {

        @ParameterizedTest(name = "{0} -> {1} is allowed")
        @CsvSource({
                "PENDING,      UNDER_REVIEW",
                "UNDER_REVIEW, APPROVED",
                "UNDER_REVIEW, REJECTED"
        })
        void legalTransitions_allowed(ClaimStatus from, ClaimStatus to) {
            assertThat(validator.isAllowed(from, to)).isTrue();
        }

        @ParameterizedTest(name = "{0} -> {1} is rejected")
        @CsvSource({
                "PENDING,  APPROVED",
                "PENDING,  REJECTED",
                "APPROVED, PENDING",
                "APPROVED, UNDER_REVIEW",
                "APPROVED, REJECTED",
                "REJECTED, PENDING",
                "REJECTED, APPROVED"
        })
        void illegalTransitions_rejected(ClaimStatus from, ClaimStatus to) {
            assertThat(validator.isAllowed(from, to)).isFalse();
        }

        @ParameterizedTest(name = "{0} -> {0} (same state) is a permitted no-op")
        @EnumSource(ClaimStatus.class)
        void sameState_allowed(ClaimStatus status) {
            assertThat(validator.isAllowed(status, status)).isTrue();
        }
    }

    @Nested
    @DisplayName("validate()")
    class Validate {

        @Test
        @DisplayName("does not throw for a legal transition")
        void legalTransition_doesNotThrow() {
            assertThatCode(() -> validator.validate(ClaimStatus.PENDING, ClaimStatus.UNDER_REVIEW))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("throws InvalidTransitionException carrying from/to for an illegal transition")
        void illegalTransition_throws() {
            assertThatThrownBy(() -> validator.validate(ClaimStatus.APPROVED, ClaimStatus.PENDING))
                    .isInstanceOf(InvalidTransitionException.class)
                    .satisfies(ex -> {
                        InvalidTransitionException ite = (InvalidTransitionException) ex;
                        assertThat(ite.getFrom()).isEqualTo(ClaimStatus.APPROVED);
                        assertThat(ite.getTo()).isEqualTo(ClaimStatus.PENDING);
                    });
        }
    }

    @Nested
    @DisplayName("isTerminal()")
    class IsTerminal {

        @ParameterizedTest
        @EnumSource(value = ClaimStatus.class, names = {"APPROVED", "REJECTED"})
        void terminalStates(ClaimStatus status) {
            assertThat(validator.isTerminal(status)).isTrue();
        }

        @ParameterizedTest
        @EnumSource(value = ClaimStatus.class, names = {"PENDING", "UNDER_REVIEW"})
        void nonTerminalStates(ClaimStatus status) {
            assertThat(validator.isTerminal(status)).isFalse();
        }
    }
}
