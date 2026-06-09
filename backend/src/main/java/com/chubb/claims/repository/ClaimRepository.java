package com.chubb.claims.repository;

import com.chubb.claims.model.Claim;
import com.chubb.claims.model.ClaimStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ClaimRepository extends JpaRepository<Claim, Long> {

    // BUG #2: Uses LIKE-style derived query — should be findByPolicyNumber (exact match).
    // Spring Data JPA generates exact match here, BUT the method name is misleading and
    // there's no index. More critically, a downstream search endpoint uses contains(),
    // which returns partial matches unintentionally.
    List<Claim> findByPolicyNumber(String policyNumber);

    List<Claim> findByStatus(ClaimStatus status);

    List<Claim> findByPolicyNumberContainingIgnoreCase(String partialPolicyNumber);
}
