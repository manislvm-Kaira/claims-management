package com.chubb.claims.service;

import com.chubb.claims.model.ClaimEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class KafkaProducerService {

    private final KafkaTemplate<String, ClaimEvent> kafkaTemplate;

    @Value("${kafka.topics.claim-submitted}")
    private String claimSubmittedTopic;

    @Value("${kafka.topics.claim-status-updated}")
    private String claimStatusUpdatedTopic;

    public void publishClaimSubmitted(ClaimEvent event) {
        log.debug("Publishing claim-submitted event for claimId={}", event.getClaimId());
        kafkaTemplate.send(claimSubmittedTopic, event.getClaimId().toString(), event);
    }

    public void publishStatusUpdated(ClaimEvent event) {
        log.debug("Publishing status-updated event for claimId={}", event.getClaimId());
        kafkaTemplate.send(claimStatusUpdatedTopic, event.getClaimId().toString(), event);
    }
}
