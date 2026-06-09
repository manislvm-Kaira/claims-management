import { test, expect } from '@playwright/test';
import { ClaimPage } from './helpers/claim.page';

/**
 * Boundary-value & negative-path E2E stubs (API-level, exercised through the browser context).
 * Traceability: ACCEPTANCE_CRITERIA_AND_TEST_PLAN.md §3.1–3.8, §6.
 *
 * Cases asserting INTENDED behaviour blocked by a known bug use `test.fixme(...)` so they are
 * reported as expected-failures rather than red. Flip to `test(...)` once the fix lands.
 */
test.describe('Claims API – boundary & negative paths', () => {
  let claimPage: ClaimPage;

  test.beforeEach(({ page }) => {
    claimPage = new ClaimPage(page);
  });

  const validBody = {
    policyNumber: 'POL-BVA-001',
    claimType: 'MEDICAL',
    amount: 100.0,
    description: 'boundary test',
  };

  // ── §3.1 Amount boundary values ───────────────────────────────────────────────

  test('TC-AMT-02: minimum valid amount 0.01 is accepted (201)', async () => {
    const res = await claimPage.submitClaimRaw({ ...validBody, amount: 0.01 });
    expect(res.status()).toBe(201);
  });

  test('TC-AMT-08: null amount is rejected (400)', async () => {
    const res = await claimPage.submitClaimRaw({ ...validBody, amount: null });
    expect(res.status()).toBe(400);
  });

  for (const amount of [0, -0.01, -100]) {
    // Bug #1 / Rule R-1: amount <= 0 currently returns 201
    test.fixme(`TC-AMT-01/03/04: amount ${amount} should be rejected (400)`, async () => {
      const res = await claimPage.submitClaimRaw({ ...validBody, amount });
      expect(res.status()).toBe(400);
    });
  }

  for (const amount of [0.005, 0.001]) {
    // Rule R-1: sub-cent precision should be rejected once amount is BigDecimal + @Digits
    test.fixme(`TC-AMT-07/10: sub-cent amount ${amount} should be rejected (400)`, async () => {
      const res = await claimPage.submitClaimRaw({ ...validBody, amount });
      expect(res.status()).toBe(400);
    });
  }

  test('TC-AMT-05: monetary value 100.10 is stored without precision loss', async () => {
    // Bug #1 (double): expected to FAIL until BigDecimal — kept active as the precision canary.
    const res = await claimPage.submitClaimRaw({ ...validBody, amount: 100.1 });
    const body = await res.json();
    expect(body.amount).toBe(100.1);
  });

  // ── §3.2 Policy number ──────────────────────────────────────────────────────────

  test('TC-POL-02: whitespace-only policy number is rejected (400)', async () => {
    const res = await claimPage.submitClaimRaw({ ...validBody, policyNumber: '   ' });
    expect(res.status()).toBe(400);
  });

  test.fixme('TC-POL-06: policy number over max length (51) is rejected (400)', async () => {
    // Rule R-4: requires @Size(max=50)
    const res = await claimPage.submitClaimRaw({ ...validBody, policyNumber: 'A'.repeat(51) });
    expect(res.status()).toBe(400);
  });

  // ── §3.3 Claim type ───────────────────────────────────────────────────────────────

  test.fixme('TC-TYP-04: unknown claim type is rejected (400)', async () => {
    // Rule R-3: constrain claimType to the canonical set
    const res = await claimPage.submitClaimRaw({ ...validBody, claimType: 'SPACE_TRAVEL' });
    expect(res.status()).toBe(400);
  });

  // ── §3.4 Description boundary (max 1000) ───────────────────────────────────────────

  test('TC-DSC-03: exactly 1000-char description accepted (201)', async () => {
    const res = await claimPage.submitClaimRaw({ ...validBody, description: 'x'.repeat(1000) });
    expect(res.status()).toBe(201);
  });

  test.fixme('TC-DSC-04: 1001-char description rejected at API boundary (400)', async () => {
    // Rule R-5: requires @Size(max=1000) on the request DTO
    const res = await claimPage.submitClaimRaw({ ...validBody, description: 'x'.repeat(1001) });
    expect(res.status()).toBe(400);
  });

  // ── §3.5 ID lookup boundaries ──────────────────────────────────────────────────────

  test('TC-ID-05: non-numeric id returns 400', async () => {
    const res = await claimPage.getClaimRaw('abc');
    expect(res.status()).toBe(400);
  });

  test.fixme('TC-ID-02: unknown id returns 404', async () => {
    // Bug #3: currently 200 with null body; expect 404 once getClaimById throws ClaimNotFoundException
    const res = await claimPage.getClaimRaw(999999);
    expect(res.status()).toBe(404);
  });

  // ── §3.6 Status transition guards ────────────────────────────────────────────────

  test('TC-ST-01: PENDING -> UNDER_REVIEW is allowed (200)', async () => {
    const id = await claimPage.createClaimViaApi({
      policyNumber: 'POL-ST-OK',
      claimType: 'AUTO',
      amount: 500,
    });
    const res = await claimPage.updateStatusRaw(id, 'UNDER_REVIEW');
    expect(res.status()).toBe(200);
  });

  test.fixme('TC-ST-05: APPROVED -> PENDING (terminal reversal) is rejected (409)', async () => {
    // Bug #2/#4 / Rule R-9: needs StatusTransitionValidator
    const id = await claimPage.createClaimViaApi({
      policyNumber: 'POL-ST-REV',
      claimType: 'AUTO',
      amount: 500,
    });
    await claimPage.updateStatusRaw(id, 'UNDER_REVIEW');
    await claimPage.updateStatusRaw(id, 'APPROVED');

    const res = await claimPage.updateStatusRaw(id, 'PENDING');
    expect(res.status()).toBe(409);
  });

  // ── §3.7 List filter ───────────────────────────────────────────────────────────────

  test.fixme('TC-LST-04: invalid status filter returns 400 (not 500)', async ({ page }) => {
    // AC-3.4 / Rule R-13
    const res = await page.request.get('http://localhost:8080/api/claims?status=BOGUS');
    expect(res.status()).toBe(400);
  });
});
