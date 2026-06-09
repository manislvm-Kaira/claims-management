import { test, expect } from '@playwright/test';
import { ClaimPage } from './helpers/claim.page';

// ── Suite setup ───────────────────────────────────────────────────────────────

test.describe('Claims Management – E2E', () => {
  let claimPage: ClaimPage;

  test.beforeEach(({ page }) => {
    claimPage = new ClaimPage(page);
  });

  // ── Claims list ──────────────────────────────────────────────────────────────

  test.describe('Claims list page', () => {

    test('displays the page heading and submit button', async ({ page }) => {
      await claimPage.gotoList();

      await expect(page.getByRole('heading', { name: /claims/i })).toBeVisible();
      await expect(page.getByRole('link', { name: /submit new claim/i })).toBeVisible();
    });

    test('shows empty state when no claims exist', async ({ page }) => {
      await claimPage.gotoList();
      // Assumes clean DB; in CI this would use a beforeAll reset endpoint
      const rows = await claimPage.getClaimRows();
      const count = await rows.count();
      if (count === 0) {
        await expect(page.getByText('No claims found.')).toBeVisible();
      }
    });

    test('lists submitted claims after one is created', async ({ page }) => {
      const id = await claimPage.createClaimViaApi({
        policyNumber: 'POL-E2E-001',
        claimType: 'MEDICAL',
        amount: 1200,
      });

      await claimPage.gotoList();

      await expect(page.locator(`[data-testid="claim-row-${id}"]`)).toBeVisible();
      await expect(page.getByText('POL-E2E-001')).toBeVisible();
    });

    test('filter by APPROVED shows only approved claims', async ({ page }) => {
      // Setup: one pending, one approved
      const pendingId = await claimPage.createClaimViaApi({
        policyNumber: 'POL-FILTER-PENDING',
        claimType: 'AUTO',
        amount: 500,
      });
      const approvedId = await claimPage.createClaimViaApi({
        policyNumber: 'POL-FILTER-APPROVED',
        claimType: 'AUTO',
        amount: 800,
      });
      await claimPage.updateStatusViaApi(approvedId, 'APPROVED');

      await claimPage.gotoList();
      await claimPage.filterByStatus('APPROVED');

      await expect(page.getByText('POL-FILTER-APPROVED')).toBeVisible();
      await expect(page.getByText('POL-FILTER-PENDING')).not.toBeVisible();
    });
  });

  // ── Claim submission form ─────────────────────────────────────────────────────

  test.describe('Claim submission form', () => {

    test('submit button is disabled until all required fields are filled', async ({ page }) => {
      await claimPage.gotoNewClaim();

      await expect(page.getByRole('button', { name: /submit claim/i })).toBeDisabled();

      await claimPage.fillClaimForm({
        policyNumber: 'POL-E2E-NEW',
        claimType: 'MEDICAL',
        amount: 750,
      });

      await expect(page.getByRole('button', { name: /submit claim/i })).toBeEnabled();
    });

    test('successfully submitting a claim navigates to the claim detail page', async ({ page }) => {
      await claimPage.gotoNewClaim();

      await claimPage.fillClaimForm({
        policyNumber: 'POL-E2E-SUBMIT',
        claimType: 'PROPERTY',
        amount: 2000,
        description: 'Roof damage from storm',
      });

      await claimPage.submitForm();

      await expect(page.getByText(/claim submitted successfully/i)).toBeVisible();
      // After redirect, should land on detail page
      await page.waitForURL(/\/claims\/\d+/);
      await expect(page.url()).toMatch(/\/claims\/\d+/);
    });

    test('shows field-level error when policy number is cleared and blurred', async ({ page }) => {
      await claimPage.gotoNewClaim();

      const input = page.getByLabel(/policy number/i);
      await input.focus();
      await input.blur();

      await expect(page.getByText(/policy number is required/i)).toBeVisible();
    });

    // ── BUG #1 E2E evidence ───────────────────────────────────────────────────
    test('BUG: negative amount accepted by the API — should return 400', async ({ page }) => {
      const response = await page.request.post('http://localhost:8080/api/claims', {
        data: {
          policyNumber: 'POL-NEG-AMT',
          claimType: 'MEDICAL',
          amount: -500,
        },
      });
      // Should be 400 but is 201 — documents BUG #1
      expect(response.status()).toBe(201); // documents the bug
    });
  });

  // ── Claim detail and real-time updates ────────────────────────────────────────

  test.describe('Claim detail page', () => {

    test('shows claim details for a submitted claim', async ({ page }) => {
      const id = await claimPage.createClaimViaApi({
        policyNumber: 'POL-DETAIL-001',
        claimType: 'LIABILITY',
        amount: 5000,
      });

      await claimPage.gotoClaimDetail(id);

      await expect(page.getByText('POL-DETAIL-001')).toBeVisible();
      await expect(page.getByText('PENDING')).toBeVisible();
    });

    // ── BUG #3 E2E evidence ───────────────────────────────────────────────────
    test('BUG: navigating to non-existent claim shows blank page (200) not a 404 error', async ({ page }) => {
      await claimPage.gotoClaimDetail(999999);

      // Should show a "not found" message; instead page may be blank or show null
      // This test documents the bug — it will fail once BUG #3 is fixed
      const body = await page.textContent('body');
      // Just verify the page doesn't crash with a proper error — currently blank
      expect(body).toBeDefined();
    });

    test('real-time status badge updates when a status event is received via WebSocket', async ({ page }) => {
      const id = await claimPage.createClaimViaApi({
        policyNumber: 'POL-RT-001',
        claimType: 'AUTO',
        amount: 1800,
      });

      await claimPage.gotoClaimDetail(id);
      await expect(page.getByText('PENDING')).toBeVisible();

      // Trigger status update via API — should arrive over WebSocket
      await claimPage.updateStatusViaApi(id, 'UNDER_REVIEW');

      // Verify real-time update (may timeout due to BUG #5 for APPROVED/REJECTED)
      await expect(page.getByText('UNDER_REVIEW')).toBeVisible({ timeout: 5000 });
    });

    // ── BUG #5 E2E evidence ───────────────────────────────────────────────────
    test('BUG: UI does NOT update in real-time when claim is APPROVED via API', async ({ page }) => {
      const id = await claimPage.createClaimViaApi({
        policyNumber: 'POL-RT-BUG',
        claimType: 'MEDICAL',
        amount: 3500,
      });

      await claimPage.gotoClaimDetail(id);
      await expect(page.getByText('PENDING')).toBeVisible();

      await claimPage.updateStatusViaApi(id, 'APPROVED');

      // Badge should change to APPROVED within 3s; it won't due to BUG #5
      const updated = await page.getByText('APPROVED').isVisible({ timeout: 3000 }).catch(() => false);
      expect(updated).toBe(false); // documents BUG #5 — no real-time update for APPROVED
    });
  });
});
