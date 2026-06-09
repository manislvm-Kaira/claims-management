package com.chubb.claims.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ClaimRequest {

    @NotBlank(message = "Policy number is required")
    private String policyNumber;

    @NotBlank(message = "Claim type is required")
    private String claimType;

    // BUG #1 (continued): No @Positive or @DecimalMin validation — negative amounts accepted
    @NotNull(message = "Amount is required")
    private Double amount;

    private String description;
}
