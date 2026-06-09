export type ClaimStatus = 'PENDING' | 'UNDER_REVIEW' | 'APPROVED' | 'REJECTED';

export interface Claim {
  id: number;
  policyNumber: string;
  claimType: string;
  amount: number;
  description?: string;
  status: ClaimStatus;
  submittedAt: string;
  updatedAt: string;
}

export interface ClaimRequest {
  policyNumber: string;
  claimType: string;
  amount: number;
  description?: string;
}

export interface ClaimEvent {
  claimId: number;
  policyNumber: string;
  eventType: string;
  newStatus: ClaimStatus;
  timestamp: string;
}

export const CLAIM_TYPES = ['MEDICAL', 'PROPERTY', 'AUTO', 'LIABILITY'] as const;

export const STATUS_LABELS: Record<ClaimStatus, string> = {
  PENDING: 'Pending',
  UNDER_REVIEW: 'Under Review',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
};

export const STATUS_BADGE_CLASSES: Record<ClaimStatus, string> = {
  PENDING: 'badge-warning',
  UNDER_REVIEW: 'badge-info',
  APPROVED: 'badge-success',
  REJECTED: 'badge-danger',
};
