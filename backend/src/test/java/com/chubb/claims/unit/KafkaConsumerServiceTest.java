package com.chubb.claims.unit;

import com.chubb.claims.model.ClaimEvent;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.service.KafkaConsumerService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("KafkaConsumerService")
class KafkaConsumerServiceTest {

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @InjectMocks
    private KafkaConsumerService kafkaConsumerService;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private ClaimEvent eventFor(Long claimId, ClaimStatus status, String eventType) {
        return ClaimEvent.builder()
                .claimId(claimId)
                .policyNumber("POL-001")
                .eventType(eventType)
                .newStatus(status)
                .timestamp(LocalDateTime.now())
                .build();
    }

    // ── handleClaimSubmitted ──────────────────────────────────────────────────

    @Nested
    @DisplayName("handleClaimSubmitted()")
    class HandleClaimSubmitted {

        @Test
        @DisplayName("broadcasts event to /topic/claims on new claim submission")
        void broadcastsToTopicClaims_onSubmission() {
            ClaimEvent event = eventFor(1L, ClaimStatus.PENDING, "CLAIM_SUBMITTED");

            kafkaConsumerService.handleClaimSubmitted(event);

            verify(messagingTemplate).convertAndSend(eq("/topic/claims"), eq(event));
        }
    }

    // ── handleStatusUpdated ───────────────────────────────────────────────────

    @Nested
    @DisplayName("handleStatusUpdated()")
    class HandleStatusUpdated {

        @Test
        @DisplayName("broadcasts update to /topic/claims/{id} when status is PENDING")
        void broadcastsUpdate_whenStatusIsPending() {
            ClaimEvent event = eventFor(1L, ClaimStatus.PENDING, "STATUS_UPDATED");

            kafkaConsumerService.handleStatusUpdated(event);

            verify(messagingTemplate).convertAndSend(eq("/topic/claims/1"), eq(event));
        }

        // ── BUG #5 EXPOSED ────────────────────────────────────────────────────
        @ParameterizedTest(name = "BUG: no WebSocket broadcast when status = {0}")
        @EnumSource(value = ClaimStatus.class, names = {"APPROVED", "REJECTED", "UNDER_REVIEW"})
        @DisplayName("BUG: silently drops WebSocket broadcast for non-PENDING status updates")
        void dropsWebSocketBroadcast_forNonPendingStatuses_bug(ClaimStatus status) {
            ClaimEvent event = eventFor(1L, status, "STATUS_UPDATED");

            kafkaConsumerService.handleStatusUpdated(event);

            // Should broadcast but does not — BUG #5
            verify(messagingTemplate, never()).convertAndSend(any(String.class), any(Object.class));
        }
    }
}
