import { Component, OnDestroy, OnInit } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';
import { Subject, takeUntil } from 'rxjs';
import { Claim, ClaimStatus, STATUS_BADGE_CLASSES, STATUS_LABELS } from '../../models/claim.model';
import { ClaimsService } from '../../services/claims.service';

@Component({
  selector: 'app-claims-list',
  standalone: true,
  imports: [CommonModule, RouterModule],
  template: `
    <div class="claims-container">
      <div class="claims-header">
        <h1>Claims</h1>
        <a routerLink="/claims/new" class="btn btn-primary">Submit New Claim</a>
      </div>

      <div class="filter-bar">
        <select (change)="onStatusFilter($event)" aria-label="Filter by status">
          <option value="">All Statuses</option>
          <option *ngFor="let s of statuses" [value]="s">{{ statusLabels[s] }}</option>
        </select>
      </div>

      <div *ngIf="loading" class="loading" aria-live="polite">Loading claims...</div>
      <div *ngIf="error" class="error" role="alert">{{ error }}</div>

      <table *ngIf="!loading && !error" aria-label="Claims list">
        <thead>
          <tr>
            <th scope="col">ID</th>
            <th scope="col">Policy Number</th>
            <th scope="col">Type</th>
            <th scope="col">Amount</th>
            <th scope="col">Status</th>
            <th scope="col">Submitted</th>
            <th scope="col">Actions</th>
          </tr>
        </thead>
        <tbody>
          <tr *ngIf="claims.length === 0">
            <td colspan="7">No claims found.</td>
          </tr>
          <tr *ngFor="let claim of claims" [attr.data-testid]="'claim-row-' + claim.id">
            <td>{{ claim.id }}</td>
            <td>{{ claim.policyNumber }}</td>
            <td>{{ claim.claimType }}</td>
            <td>{{ claim.amount | currency }}</td>
            <td>
              <span [class]="'badge ' + badgeClasses[claim.status]">
                {{ statusLabels[claim.status] }}
              </span>
            </td>
            <td>{{ claim.submittedAt | date:'short' }}</td>
            <td>
              <a [routerLink]="['/claims', claim.id]" class="btn btn-sm">View</a>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  `,
})
export class ClaimsListComponent implements OnInit, OnDestroy {
  claims: Claim[] = [];
  loading = false;
  error: string | null = null;
  statuses: ClaimStatus[] = ['PENDING', 'UNDER_REVIEW', 'APPROVED', 'REJECTED'];
  statusLabels = STATUS_LABELS;
  badgeClasses = STATUS_BADGE_CLASSES;

  private destroy$ = new Subject<void>();

  constructor(private claimsService: ClaimsService) {}

  ngOnInit(): void {
    this.loadClaims();
    this.subscribeToRealTimeUpdates();
  }

  ngOnDestroy(): void {
    this.destroy$.next();
    this.destroy$.complete();
  }

  loadClaims(status?: ClaimStatus): void {
    this.loading = true;
    this.error = null;
    this.claimsService.getClaims(status)
      .pipe(takeUntil(this.destroy$))
      .subscribe({
        next: (claims) => {
          this.claims = claims;
          this.loading = false;
        },
        error: (err) => {
          this.error = 'Failed to load claims. Please try again.';
          this.loading = false;
        },
      });
  }

  onStatusFilter(event: Event): void {
    const value = (event.target as HTMLSelectElement).value as ClaimStatus | '';
    this.loadClaims(value || undefined);
  }

  private subscribeToRealTimeUpdates(): void {
    this.claimsService.getClaimUpdates()
      .pipe(takeUntil(this.destroy$))
      .subscribe((event) => {
        const idx = this.claims.findIndex((c) => c.id === event.claimId);
        if (idx >= 0) {
          this.claims[idx] = { ...this.claims[idx], status: event.newStatus };
        }
      });
  }
}
