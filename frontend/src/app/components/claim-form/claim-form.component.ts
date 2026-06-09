import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormBuilder, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { CLAIM_TYPES } from '../../models/claim.model';
import { ClaimsService } from '../../services/claims.service';

@Component({
  selector: 'app-claim-form',
  standalone: true,
  imports: [CommonModule, ReactiveFormsModule],
  template: `
    <div class="form-container">
      <h1>Submit New Claim</h1>

      <form [formGroup]="claimForm" (ngSubmit)="onSubmit()" novalidate>

        <div class="form-group">
          <label for="policyNumber">Policy Number *</label>
          <input id="policyNumber" formControlName="policyNumber" type="text"
                 aria-describedby="policyNumberError" />
          <span id="policyNumberError" class="error"
                *ngIf="claimForm.get('policyNumber')?.invalid && claimForm.get('policyNumber')?.touched"
                role="alert">
            Policy number is required.
          </span>
        </div>

        <div class="form-group">
          <label for="claimType">Claim Type *</label>
          <select id="claimType" formControlName="claimType">
            <option value="">Select a type</option>
            <option *ngFor="let t of claimTypes" [value]="t">{{ t }}</option>
          </select>
          <span class="error"
                *ngIf="claimForm.get('claimType')?.invalid && claimForm.get('claimType')?.touched"
                role="alert">
            Claim type is required.
          </span>
        </div>

        <div class="form-group">
          <label for="amount">Amount (USD) *</label>
          <input id="amount" formControlName="amount" type="number" min="0.01" step="0.01"
                 aria-describedby="amountError" />
          <span id="amountError" class="error"
                *ngIf="claimForm.get('amount')?.invalid && claimForm.get('amount')?.touched"
                role="alert">
            Amount must be greater than zero.
          </span>
        </div>

        <div class="form-group">
          <label for="description">Description</label>
          <textarea id="description" formControlName="description" rows="4"></textarea>
        </div>

        <div *ngIf="submitError" class="error" role="alert">{{ submitError }}</div>
        <div *ngIf="submitSuccess" class="success" aria-live="polite">Claim submitted successfully!</div>

        <button type="submit" [disabled]="claimForm.invalid || submitting">
          {{ submitting ? 'Submitting...' : 'Submit Claim' }}
        </button>
      </form>
    </div>
  `,
})
export class ClaimFormComponent {
  claimTypes = CLAIM_TYPES;
  submitting = false;
  submitError: string | null = null;
  submitSuccess = false;

  claimForm: FormGroup;

  constructor(private fb: FormBuilder, private claimsService: ClaimsService, private router: Router) {
    this.claimForm = this.fb.group({
      policyNumber: ['', Validators.required],
      claimType: ['', Validators.required],
      // BUG #1 reflected in UI: min(0.01) but the validator only requires the field is present.
      // A user can type -100 and the form will submit (HTML min is not enforced by Angular validators here).
      amount: [null, [Validators.required, Validators.min(0.01)]],
      description: [''],
    });
  }

  onSubmit(): void {
    if (this.claimForm.invalid) return;

    this.submitting = true;
    this.submitError = null;

    this.claimsService.submitClaim(this.claimForm.value).subscribe({
      next: (claim) => {
        this.submitting = false;
        this.submitSuccess = true;
        setTimeout(() => this.router.navigate(['/claims', claim.id]), 1500);
      },
      error: () => {
        this.submitting = false;
        this.submitError = 'Failed to submit claim. Please try again.';
      },
    });
  }
}
