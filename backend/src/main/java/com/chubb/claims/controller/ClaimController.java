package com.chubb.claims.controller;

import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimRequest;
import com.chubb.claims.model.ClaimStatus;
import com.chubb.claims.service.ClaimService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/claims")
@CrossOrigin(origins = "*")
@RequiredArgsConstructor
public class ClaimController {

    private final ClaimService claimService;

    @PostMapping
    public ResponseEntity<Claim> createClaim(@Valid @RequestBody ClaimRequest request) {
        Claim claim = claimService.createClaim(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(claim);
    }

    @GetMapping
    public ResponseEntity<List<Claim>> getAllClaims(
            @RequestParam(required = false) String policyNumber,
            @RequestParam(required = false) String status) {

        if (policyNumber != null) {
            return ResponseEntity.ok(claimService.searchClaimsByPolicyNumber(policyNumber));
        }
        if (status != null) {
            return ResponseEntity.ok(claimService.getClaimsByStatus(ClaimStatus.valueOf(status)));
        }
        return ResponseEntity.ok(claimService.getAllClaims());
    }

    // BUG #3 manifests here: service returns null for missing claim,
    // but this method calls .getBody() chaining — actually it returns the null claim
    // directly with a 200 OK instead of 404. A proper fix would be:
    //   claimService.getClaimById(id) -> throw NotFoundException -> 404
    @GetMapping("/{id}")
    public ResponseEntity<Claim> getClaimById(@PathVariable Long id) {
        Claim claim = claimService.getClaimById(id);
        // Missing null check — returns 200 with null body instead of 404
        return ResponseEntity.ok(claim);
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<Claim> updateStatus(
            @PathVariable Long id,
            @RequestBody Map<String, String> body) {
        String statusStr = body.get("status");
        if (statusStr == null) {
            return ResponseEntity.badRequest().build();
        }
        try {
            ClaimStatus newStatus = ClaimStatus.valueOf(statusStr.toUpperCase());
            Claim updated = claimService.updateClaimStatus(id, newStatus);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
    }
}
