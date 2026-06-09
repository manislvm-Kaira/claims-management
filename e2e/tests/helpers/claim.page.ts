/**
 * Page Object for the Claims application.
 * Centralises selectors and actions — keeps test code free of implementation detail.
 */
import { APIResponse, Page, expect } from '@playwright/test';

export const API_BASE = 'http://localhost:8080/api/claims';

export class ClaimPage {
  constructor(private page: Page) {}

  async gotoList() {
    await this.page.goto('/claims');
    await this.page.waitForLoadState('networkidle');
  }

  async gotoNewClaim() {
    await this.page.goto('/claims/new');
  }

  async gotoClaimDetail(id: number) {
    await this.page.goto(`/claims/${id}`);
    await this.page.waitForLoadState('networkidle');
  }

  async getClaimRows() {
    return this.page.locator('tr[data-testid^="claim-row-"]');
  }

  async filterByStatus(status: string) {
    await this.page.getByRole('combobox', { name: /filter by status/i }).selectOption(status);
    await this.page.waitForResponse((r) => r.url().includes('/api/claims'));
  }

  async fillClaimForm(data: {
    policyNumber: string;
    claimType: string;
    amount: number;
    description?: string;
  }) {
    await this.page.getByLabel(/policy number/i).fill(data.policyNumber);
    await this.page.getByLabel(/claim type/i).selectOption(data.claimType);
    await this.page.getByLabel(/amount/i).fill(String(data.amount));
    if (data.description) {
      await this.page.getByLabel(/description/i).fill(data.description);
    }
  }

  async submitForm() {
    await this.page.getByRole('button', { name: /submit claim/i }).click();
  }

  async createClaimViaApi(data: {
    policyNumber: string;
    claimType: string;
    amount: number;
  }): Promise<number> {
    const response = await this.page.request.post('http://localhost:8080/api/claims', {
      data: { ...data, description: 'E2E test claim' },
    });
    const claim = await response.json();
    return claim.id;
  }

  async updateStatusViaApi(id: number, status: string) {
    await this.page.request.patch(`http://localhost:8080/api/claims/${id}/status`, {
      data: { status },
    });
  }

  /** Raw POST that returns the APIResponse — for asserting status codes on negative/boundary cases. */
  async submitClaimRaw(data: Record<string, unknown>): Promise<APIResponse> {
    return this.page.request.post(API_BASE, { data });
  }

  /** Raw GET by id — for 404/boundary assertions. */
  async getClaimRaw(id: number | string): Promise<APIResponse> {
    return this.page.request.get(`${API_BASE}/${id}`);
  }

  /** Raw PATCH status — for transition-guard assertions. */
  async updateStatusRaw(id: number, status: string): Promise<APIResponse> {
    return this.page.request.patch(`${API_BASE}/${id}/status`, { data: { status } });
  }
}
