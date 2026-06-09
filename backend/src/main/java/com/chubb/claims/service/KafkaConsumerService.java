package com.chubb.claims.service;

import com.chubb.claims.model.ClaimEvent;
import com.chubb.claims.model.ClaimStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaConsumerService {

    private final SimpMessagingTemplate messagingTemplate;

    @KafkaListener(topics = "${kafka.topics.claim-submitted}", groupId = "${spring.kafka.consumer.group-id}")
    public void handleClaimSubmitted(ClaimEvent event) {
        log.info("Received claim-submitted event for claimId={}", event.getClaimId());
        // Broadcast new claim to all connected WebSocket clients
        messagingTemplate.convertAndSend("/topic/claims", event);
    }

    @KafkaListener(topics = "${kafka.topics.claim-status-updated}", groupId = "${spring.kafka.consumer.group-id}")
    public void handleStatusUpdated(ClaimEvent event) {
        log.info("Received status-updated event for claimId={}, newStatus={}", event.getClaimId(), event.getNewStatus());

        // BUG #5: WebSocket update only sent for PENDING status.
        // APPROVED and REJECTED status changes are silently dropped — UI never updates in real-time.
        if (event.getNewStatus() == ClaimStatus.PENDING) {
            messagingTemplate.convertAndSend("/topic/claims/" + event.getClaimId(), event);
        }
    }
}
