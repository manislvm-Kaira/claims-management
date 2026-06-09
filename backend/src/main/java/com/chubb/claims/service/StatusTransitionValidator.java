package com.chubb.claims.service;

import com.chubb.claims.exception.InvalidTransitionException;
import com.chubb.claims.model.ClaimStatus;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Guards the claim lifecycle state machine:
 *   PENDING -> UNDER_REVIEW -> APPROVED | REJECTED
 * APPROVED and REJECTED are terminal (no outbound transitions).
 *
 * Supports the Bug #2 / Bug #4 fix. NOT yet wired into ClaimService — the existing
 * bug-documenting tests still assert the permissive behaviour. To enable enforcement,
 * inject this validator into ClaimService.updateClaimStatus and call validate(from, to)
 * before persisting (and remove the @Disabled markers on the transition test stubs).
 */
@Component
public class StatusTransitionValidator {

    private static final Map<ClaimStatus, Set<ClaimStatus>> ALLOWED = new EnumMap<>(ClaimStatus.class);

    static {
        ALLOWED.put(ClaimStatus.PENDING, EnumSet.of(ClaimStatus.UNDER_REVIEW));
        ALLOWED.put(ClaimStatus.UNDER_REVIEW, EnumSet.of(ClaimStatus.APPROVED, ClaimStatus.REJECTED));
        ALLOWED.put(ClaimStatus.APPROVED, EnumSet.noneOf(ClaimStatus.class));
        ALLOWED.put(ClaimStatus.REJECTED, EnumSet.noneOf(ClaimStatus.class));
    }

    /**
     * @return true if moving {@code from -> to} is permitted. Same-state (from == to)
     *         is treated as a permitted no-op (Rule R-8); the caller decides whether to
     *         persist / emit an event.
     */
    public boolean isAllowed(ClaimStatus from, ClaimStatus to) {
        if (from == to) {
            return true;
        }
        return ALLOWED.getOrDefault(from, EnumSet.noneOf(ClaimStatus.class)).contains(to);
    }

    /**
     * Throws {@link InvalidTransitionException} (HTTP 409) if the transition is not permitted.
     */
    public void validate(ClaimStatus from, ClaimStatus to) {
        if (!isAllowed(from, to)) {
            throw new InvalidTransitionException(from, to);
        }
    }

    /** @return true when {@code status} has no outbound transitions. */
    public boolean isTerminal(ClaimStatus status) {
        return ALLOWED.getOrDefault(status, EnumSet.noneOf(ClaimStatus.class)).isEmpty();
    }
}
