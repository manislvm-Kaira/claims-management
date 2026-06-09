import { render, screen, fireEvent, waitFor, within } from '@testing-library/angular';
import { provideRouter } from '@angular/router';
import { of, throwError, Subject } from 'rxjs';
import { ClaimsListComponent } from './claims-list.component';
import { ClaimsService } from '../../services/claims.service';
import { Claim, ClaimEvent } from '../../models/claim.model';

// ── Fixtures ────────────────────────────────────────────────────────────────

const PENDING_CLAIM: Claim = {
  id: 1,
  policyNumber: 'POL-001',
  claimType: 'MEDICAL',
  amount: 1500,
  status: 'PENDING',
  submittedAt: '2024-01-15T10:00:00',
  updatedAt: '2024-01-15T10:00:00',
};

const APPROVED_CLAIM: Claim = {
  id: 2,
  policyNumber: 'POL-002',
  claimType: 'AUTO',
  amount: 3000,
  status: 'APPROVED',
  submittedAt: '2024-01-14T09:00:00',
  updatedAt: '2024-01-15T11:00:00',
};

function createServiceSpy(
  claims: Claim[] = [PENDING_CLAIM, APPROVED_CLAIM],
  updates$: Subject<ClaimEvent> = new Subject()
) {
  return {
    getClaims: jest.fn().mockReturnValue(of(claims)),
    getClaimUpdates: jest.fn().mockReturnValue(updates$.asObservable()),
    connectWebSocket: jest.fn(),
  };
}

async function renderComponent(serviceSpy = createServiceSpy()) {
  return render(ClaimsListComponent, {
    providers: [
      { provide: ClaimsService, useValue: serviceSpy },
      provideRouter([]),
    ],
  });
}

// ── Tests ────────────────────────────────────────────────────────────────────

describe('ClaimsListComponent', () => {

  describe('initial load', () => {
    it('renders all claims returned by the service', async () => {
      await renderComponent();

      expect(screen.getByText('POL-001')).toBeInTheDocument();
      expect(screen.getByText('POL-002')).toBeInTheDocument();
    });

    it('displays a status badge for each claim', async () => {
      await renderComponent();

      expect(screen.getByText('Pending')).toBeInTheDocument();
      expect(screen.getByText('Approved')).toBeInTheDocument();
    });

    it('shows "No claims found." when the list is empty', async () => {
      const spy = createServiceSpy([]);
      await renderComponent(spy);

      expect(screen.getByText('No claims found.')).toBeInTheDocument();
    });

    it('shows an error message when the API call fails', async () => {
      const spy = {
        getClaims: jest.fn().mockReturnValue(throwError(() => new Error('Network error'))),
        getClaimUpdates: jest.fn().mockReturnValue(of()),
      };
      await renderComponent(spy as any);

      expect(screen.getByRole('alert')).toHaveTextContent('Failed to load claims');
    });

    it('renders a "Submit New Claim" link', async () => {
      await renderComponent();

      expect(screen.getByRole('link', { name: /submit new claim/i })).toBeInTheDocument();
    });
  });

  describe('status filter', () => {
    it('calls getClaims with selected status when filter changes', async () => {
      const spy = createServiceSpy();
      await renderComponent(spy);

      const select = screen.getByRole('combobox', { name: /filter by status/i });
      fireEvent.change(select, { target: { value: 'APPROVED' } });

      await waitFor(() => {
        expect(spy.getClaims).toHaveBeenCalledWith('APPROVED');
      });
    });

    it('calls getClaims with no argument when "All Statuses" is selected', async () => {
      const spy = createServiceSpy();
      await renderComponent(spy);

      const select = screen.getByRole('combobox', { name: /filter by status/i });
      fireEvent.change(select, { target: { value: '' } });

      await waitFor(() => {
        expect(spy.getClaims).toHaveBeenCalledWith(undefined);
      });
    });
  });

  describe('real-time updates via WebSocket', () => {
    it('updates the status badge when a ClaimEvent is received', async () => {
      const updates$ = new Subject<ClaimEvent>();
      const spy = createServiceSpy([PENDING_CLAIM], updates$);
      await renderComponent(spy);

      expect(screen.getByText('Pending')).toBeInTheDocument();

      updates$.next({
        claimId: 1,
        policyNumber: 'POL-001',
        eventType: 'STATUS_UPDATED',
        newStatus: 'APPROVED',
        timestamp: new Date().toISOString(),
      });

      await waitFor(() => {
        expect(screen.getByText('Approved')).toBeInTheDocument();
        expect(screen.queryByText('Pending')).not.toBeInTheDocument();
      });
    });

    it('ignores events for claim ids not in the current list', async () => {
      const updates$ = new Subject<ClaimEvent>();
      const spy = createServiceSpy([PENDING_CLAIM], updates$);
      await renderComponent(spy);

      updates$.next({
        claimId: 9999,
        policyNumber: 'POL-UNKNOWN',
        eventType: 'STATUS_UPDATED',
        newStatus: 'REJECTED',
        timestamp: new Date().toISOString(),
      });

      await waitFor(() => {
        // Original data unchanged
        expect(screen.getByText('Pending')).toBeInTheDocument();
      });
    });
  });

  describe('accessibility', () => {
    it('table has accessible label', async () => {
      await renderComponent();
      expect(screen.getByRole('table', { name: /claims list/i })).toBeInTheDocument();
    });

    it('each row has a View link', async () => {
      await renderComponent();
      const viewLinks = screen.getAllByRole('link', { name: /view/i });
      expect(viewLinks).toHaveLength(2);
    });
  });
});
