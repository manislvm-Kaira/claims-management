package com.chubb.claims.exception;

import com.chubb.claims.model.ClaimStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Thrown when a claim status change violates the lifecycle state machine
 * (e.g. a terminal state reversal, or skipping UNDER_REVIEW).
 *
 * Mapped to HTTP 409 Conflict per Rule R-9 — a state conflict, not malformed input.
 * Supports Bug #2 / Bug #4 fixes.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class InvalidTransitionException extends RuntimeException {

    private final ClaimStatus from;
    private final ClaimStatus to;

    public InvalidTransitionException(ClaimStatus from, ClaimStatus to) {
        super("Illegal status transition: " + from + " -> " + to);
        this.from = from;
        this.to = to;
    }

    public ClaimStatus getFrom() {
        return from;
    }

    public ClaimStatus getTo() {
        return to;
    }
}
