package com.chubb.claims.unit;

import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimRequest;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.repository.ClaimRepository;
import com.chubb.claims.service.ClaimService;
import com.chubb.claims.service.KafkaProducerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ClaimService")
class ClaimServiceTest {

    @Mock
    private ClaimRepository claimRepository;

    @Mock
    private KafkaProducerService kafkaProducerService;

    @InjectMocks
    private ClaimService claimService;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private ClaimRequest validRequest() {
        ClaimRequest r = new ClaimRequest();
        r.setPolicyNumber("POL-001");
        r.setClaimType("MEDICAL");
        r.setAmount(1500.00);
        r.setDescription("Hospital visit");
        return r;
    }

    private Claim savedClaim(Long id, ClaimStatus status) {
        return Claim.builder()
                .id(id)
                .policyNumber("POL-001")
                .claimType("MEDICAL")
                .amount(1500.00)
                .status(status)
                .build();
    }

    // ── createClaim ───────────────────────────────────────────────────────────

    @Nested
    @DisplayName("createClaim()")
    class CreateClaim {

        @Test
        @DisplayName("persists claim with PENDING status and publishes Kafka event")
        void createsClaim_withPendingStatus_andPublishesEvent() {
            Claim persisted = savedClaim(1L, ClaimStatus.PENDING);
            when(claimRepository.save(any(Claim.class))).thenReturn(persisted);

            Claim result = claimService.createClaim(validRequest());

            assertThat(result.getStatus()).isEqualTo(ClaimStatus.PENDING);
            assertThat(result.getId()).isEqualTo(1L);
            verify(kafkaProducerService).publishClaimSubmitted(any());
        }

        @Test
        @DisplayName("maps all request fields to the persisted entity")
        void mapsRequestFieldsToEntity() {
            ClaimRequest request = validRequest();
            ArgumentCaptor<Claim> captor = ArgumentCaptor.forClass(Claim.class);
            when(claimRepository.save(captor.capture())).thenAnswer(inv -> {
                Claim c = inv.getArgument(0);
                c.setId(1L);
                return c;
            });

            claimService.createClaim(request);

            Claim saved = captor.getValue();
            assertThat(saved.getPolicyNumber()).isEqualTo("POL-001");
            assertThat(saved.getClaimType()).isEqualTo("MEDICAL");
            assertThat(saved.getAmount()).isEqualTo(1500.00);
        }

        // ── BUG #1 EXPOSED ────────────────────────────────────────────────────
        @Test
        @DisplayName("BUG: accepts negative amount — should reject with validation error")
        void acceptsNegativeAmount_bug() {
            ClaimRequest request = validRequest();
            request.setAmount(-500.00);

            Claim persisted = Claim.builder().id(1L).amount(-500.00).status(ClaimStatus.PENDING).build();
            when(claimRepository.save(any())).thenReturn(persisted);

            // This should throw a validation exception but currently succeeds — BUG #1
            Claim result = claimService.createClaim(request);
            assertThat(result.getAmount()).isNegative(); // documents the bug
        }
    }

    // ── getClaimById ──────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getClaimById()")
    class GetClaimById {

        @Test
        @DisplayName("returns claim when it exists")
        void returnsExistingClaim() {
            when(claimRepository.findById(1L)).thenReturn(Optional.of(savedClaim(1L, ClaimStatus.PENDING)));

            Claim result = claimService.getClaimById(1L);

            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(1L);
        }

        // ── BUG #3 EXPOSED ────────────────────────────────────────────────────
        @Test
        @DisplayName("BUG: returns null for unknown id — should throw NotFoundException")
        void returnsNull_forUnknownId_bug() {
            when(claimRepository.findById(999L)).thenReturn(Optional.empty());

            // Should throw an exception but returns null — BUG #3
            Claim result = claimService.getClaimById(999L);
            assertThat(result).isNull(); // documents the bug; callers get NPE
        }
    }

    // ── updateClaimStatus ─────────────────────────────────────────────────────

    @Nested
    @DisplayName("updateClaimStatus()")
    class UpdateClaimStatus {

        @Test
        @DisplayName("updates status and publishes Kafka event")
        void updatesStatus_andPublishesEvent() {
            Claim existing = savedClaim(1L, ClaimStatus.PENDING);
            when(claimRepository.findById(1L)).thenReturn(Optional.of(existing));
            when(claimRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            Claim result = claimService.updateClaimStatus(1L, ClaimStatus.UNDER_REVIEW);

            assertThat(result.getStatus()).isEqualTo(ClaimStatus.UNDER_REVIEW);
            verify(kafkaProducerService).publishStatusUpdated(any());
        }

        @Test
        @DisplayName("throws IllegalArgumentException for unknown claim id")
        void throwsException_forUnknownClaim() {
            when(claimRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> claimService.updateClaimStatus(999L, ClaimStatus.APPROVED))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("999");
        }

        // ── BUG #4 EXPOSED ────────────────────────────────────────────────────
        @Test
        @DisplayName("BUG: allows invalid transition APPROVED -> PENDING — should be rejected")
        void allowsInvalidTransition_approvedToPending_bug() {
            Claim approvedClaim = savedClaim(1L, ClaimStatus.APPROVED);
            when(claimRepository.findById(1L)).thenReturn(Optional.of(approvedClaim));
            when(claimRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            // Should throw InvalidStateTransitionException but currently succeeds — BUG #4
            Claim result = claimService.updateClaimStatus(1L, ClaimStatus.PENDING);
            assertThat(result.getStatus()).isEqualTo(ClaimStatus.PENDING); // documents the bug
        }

        @Test
        @DisplayName("BUG: allows invalid transition REJECTED -> APPROVED — should be rejected")
        void allowsInvalidTransition_rejectedToApproved_bug() {
            Claim rejectedClaim = savedClaim(1L, ClaimStatus.REJECTED);
            when(claimRepository.findById(1L)).thenReturn(Optional.of(rejectedClaim));
            when(claimRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            Claim result = claimService.updateClaimStatus(1L, ClaimStatus.APPROVED);
            assertThat(result.getStatus()).isEqualTo(ClaimStatus.APPROVED); // documents the bug
        }
    }

    // ── getAllClaims ──────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getAllClaims()")
    class GetAllClaims {

        @Test
        @DisplayName("delegates to repository and returns all claims")
        void returnsAllClaims() {
            List<Claim> claims = List.of(savedClaim(1L, ClaimStatus.PENDING), savedClaim(2L, ClaimStatus.APPROVED));
            when(claimRepository.findAll()).thenReturn(claims);

            List<Claim> result = claimService.getAllClaims();

            assertThat(result).hasSize(2);
            verify(claimRepository).findAll();
        }
    }
}
