import { config } from '../../config/env';
import { randomToken } from '../../lib/crypto';
import type { PaymentGateway } from './gateway';

/**
 * SANDBOX gateway — clearly labeled LOCAL TEST ENVIRONMENT ONLY.
 *
 * Deterministic in-memory store keyed by authority. Only active when
 * PAYMENTS_SANDBOX==="true"; src/config/env.ts refuses to boot in production
 * with the sandbox enabled, so this can never handle real money or pretend a
 * real gateway succeeded.
 *
 * Flow: createPayment stores a PENDING record -> the user opens
 * /payments/sandbox.html -> Confirm marks the record APPROVED (simulating the
 * user paying on the gateway page) -> POST /api/payments/:id/verify then
 * verifies successfully. Cancel marks the record CANCELED so verification
 * fails and the payment is honestly marked FAILED.
 */

interface SandboxRecord {
  authority: string;
  amount: number;
  currency: string;
  description: string;
  state: 'PENDING' | 'APPROVED' | 'CANCELED';
  refId: string;
  createdAt: Date;
}

export class SandboxGateway implements PaymentGateway {
  readonly name = 'sandbox';

  private readonly records = new Map<string, SandboxRecord>();

  async createPayment(amount: number, currency: string, description: string) {
    const authority = `sbx_${randomToken(16)}`;
    this.records.set(authority, {
      authority,
      amount,
      currency,
      description,
      state: 'PENDING',
      refId: randomToken(8),
      createdAt: new Date(),
    });
    return {
      authority,
      redirectUrl: `${config.publicBaseUrl}/payments/sandbox.html?authority=${encodeURIComponent(authority)}`,
    };
  }

  /** Sandbox-only capability: full redirect URL once the payment row exists. */
  redirectFor(authority: string, paymentId: string): string {
    return (
      `${config.publicBaseUrl}/payments/sandbox.html` +
      `?authority=${encodeURIComponent(authority)}&paymentId=${encodeURIComponent(paymentId)}`
    );
  }

  async verifyPayment(authority: string, amount: number) {
    const record = this.records.get(authority);
    if (!record) {
      // Unknown/expired authority (e.g. server restarted) — honest failure.
      return { verified: false, raw: { error: 'unknown_authority', authority } };
    }
    if (record.state === 'CANCELED') {
      return { verified: false, raw: { state: record.state, authority } };
    }
    if (record.state !== 'APPROVED') {
      return { verified: false, raw: { state: record.state, authority, hint: 'confirm the payment on the sandbox page first' } };
    }
    if (record.amount !== amount) {
      return { verified: false, raw: { error: 'amount_mismatch', expected: record.amount, actual: amount } };
    }
    return { verified: true, refId: record.refId, raw: { authority, state: record.state, refId: record.refId } };
  }

  /** Simulates the user confirming (paying) on the gateway page. */
  confirmAuthority(authority: string): boolean {
    const record = this.records.get(authority);
    if (!record) return false;
    record.state = 'APPROVED';
    return true;
  }

  /** Simulates the user canceling on the gateway page. */
  cancelAuthority(authority: string): boolean {
    const record = this.records.get(authority);
    if (!record) return false;
    record.state = 'CANCELED';
    return true;
  }
}

export const sandboxGateway = new SandboxGateway();
