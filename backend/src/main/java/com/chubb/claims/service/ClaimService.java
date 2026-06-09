package com.chubb.claims.service;

import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimEvent;
import com.chubb.claims.model.ClaimRequest;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.repository.ClaimRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClaimService {

    private final ClaimRepository claimRepository;
    private final KafkaProducerService kafkaProducerService;

    @Transactional
    public Claim createClaim(ClaimRequest request) {
        // BUG #1 manifests here: no validation that amount > 0
        Claim claim = Claim.builder()
                .policyNumber(request.getPolicyNumber())
                .claimType(request.getClaimType())
                .amount(request.getAmount())
                .description(request.getDescription())
                .status(ClaimStatus.PENDING)
                .build();

        Claim saved = claimRepository.save(claim);
        log.info("Claim created with id={}", saved.getId());

        ClaimEvent event = ClaimEvent.builder()
                .claimId(saved.getId())
                .policyNumber(saved.getPolicyNumber())
                .eventType("CLAIM_SUBMITTED")
                .newStatus(ClaimStatus.PENDING)
                .timestamp(LocalDateTime.now())
                .build();

        kafkaProducerService.publishClaimSubmitted(event);
        return saved;
    }

    public List<Claim> getAllClaims() {
        return claimRepository.findAll();
    }

    // BUG #3: Returns null instead of throwing an exception when claim not found.
    // Callers must null-check; controller does not — causes NullPointerException -> 500.
    public Claim getClaimById(Long id) {
        return claimRepository.findById(id).orElse(null);
    }

    @Transactional
    public Claim updateClaimStatus(Long id, ClaimStatus newStatus) {
        Claim claim = claimRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Claim not found: " + id));

        // BUG #4: No status transition validation.
        // An APPROVED or REJECTED claim can be moved back to PENDING without restriction.
        claim.setStatus(newStatus);
        Claim updated = claimRepository.save(claim);

        ClaimEvent event = ClaimEvent.builder()
                .claimId(updated.getId())
                .policyNumber(updated.getPolicyNumber())
                .eventType("STATUS_UPDATED")
                .newStatus(newStatus)
                .timestamp(LocalDateTime.now())
                .build();

        kafkaProducerService.publishStatusUpdated(event);
        return updated;
    }

    public List<Claim> getClaimsByPolicyNumber(String policyNumber) {
        return claimRepository.findByPolicyNumber(policyNumber);
    }

    public List<Claim> searchClaimsByPolicyNumber(String partial) {
        return claimRepository.findByPolicyNumberContainingIgnoreCase(partial);
    }

    public List<Claim> getClaimsByStatus(ClaimStatus status) {
        return claimRepository.findByStatus(status);
    }
}
