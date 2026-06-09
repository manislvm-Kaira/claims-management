package com.chubb.claims.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClaimEvent {
    private Long claimId;
    private String policyNumber;
    private String eventType;   // "CLAIM_SUBMITTED" | "STATUS_UPDATED"
    private ClaimStatus newStatus;
    private LocalDateTime timestamp;
}
