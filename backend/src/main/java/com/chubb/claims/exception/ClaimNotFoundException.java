package com.chubb.claims.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a claim cannot be found by id.
 *
 * Mapped to HTTP 404 Not Found. Supports the Bug #3 fix: ClaimService.getClaimById
 * currently returns null (controller wraps it in 200 + empty body); it should instead
 * throw this exception so the API returns a proper 404.
 */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ClaimNotFoundException extends RuntimeException {

    private final Long claimId;

    public ClaimNotFoundException(Long claimId) {
        super("Claim not found: " + claimId);
        this.claimId = claimId;
    }

    public Long getClaimId() {
        return claimId;
    }
}
