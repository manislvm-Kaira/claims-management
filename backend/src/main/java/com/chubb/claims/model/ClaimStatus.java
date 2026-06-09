package com.chubb.claims.model;

/**
 * Represents the lifecycle states of an insurance claim.
 * Valid transitions: PENDING -> UNDER_REVIEW -> APPROVED | REJECTED
 */
public enum ClaimStatus {
    PENDING,
    UNDER_REVIEW,
    APPROVED,
    REJECTED
}
