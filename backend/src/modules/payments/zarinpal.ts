import { config } from '../../config/env';
import { AppError } from '../../lib/errors';
import type { PaymentGateway } from './gateway';

/**
 * Zarinpal gateway adapter — REAL HTTP calls to the Zarinpal PGv4 API.
 *
 * Honest failure policy: when ZARINPAL_MERCHANT_ID is not configured, every
 * call fails with 503 PAYMENT_GATEWAY_NOT_CONFIGURED instead of pretending to
 * work. Network/protocol errors are surfaced as gateway errors.
 *
 * Docs: docs/PAYMENT_SETUP.md in the repository, or backend/README.md.
 */

const ZARINPAL_REQUEST_URL = 'https://payment.zarinpal.com/pg/v4/payment/request.json';
const ZARINPAL_VERIFY_URL = 'https://payment.zarinpal.com/pg/v4/payment/verify.json';
const ZARINPAL_STARTPAY_BASE = 'https://payment.zarinpal.com/pg/StartPay';
const REQUEST_TIMEOUT_MS = 15_000;

/** Minimal structural typing over global fetch — no DOM lib required. */
type FetchLike = (
  url: string,
  init?: { method?: string; headers?: Record<string, string>; body?: string; signal?: AbortSignal },
) => Promise<{ ok: boolean; status: number; json: () => Promise<unknown>; text: () => Promise<string> }>;

function getFetch(): FetchLike {
  const impl = (globalThis as { fetch?: unknown }).fetch;
  if (typeof impl !== 'function') {
    throw new AppError(503, 'Runtime does not provide a global fetch implementation', 'PAYMENT_GATEWAY_NOT_CONFIGURED');
  }
  return impl as FetchLike;
}

interface ZarinpalEnvelope<T> {
  data?: T;
  errors?: unknown;
}

interface ZarinpalRequestData {
  authority: string;
  code: number;
  message?: string;
}

interface ZarinpalVerifyData {
  code: number;
  message?: string;
  ref_id?: number;
  card_pan?: string;
  card_hash?: string;
}

export function merchantConfigured(): boolean {
  return config.zarinpalMerchantId.length > 0;
}

function assertConfigured(): void {
  if (!merchantConfigured()) {
    throw new AppError(
      503,
      'Zarinpal is not configured: set ZARINPAL_MERCHANT_ID in the environment. ' +
        'See docs/PAYMENT_SETUP.md (repository) or backend/README.md (Payments section).',
      'PAYMENT_GATEWAY_NOT_CONFIGURED',
    );
  }
}

async function postJson<T>(url: string, body: unknown): Promise<ZarinpalEnvelope<T>> {
  const doFetch = getFetch();
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    const response = await doFetch(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
      body: JSON.stringify(body),
      signal: controller.signal,
    });
    const rawText = await response.text();
    try {
      return JSON.parse(rawText) as ZarinpalEnvelope<T>;
    } catch {
      throw new AppError(
        502,
        `Unexpected non-JSON response from Zarinpal (HTTP ${response.status})`,
        'GATEWAY_ERROR',
      );
    }
  } catch (err) {
    if (err instanceof AppError) throw err;
    if (err instanceof Error && err.name === 'AbortError') {
      throw new AppError(504, 'Zarinpal request timed out', 'GATEWAY_TIMEOUT');
    }
    throw new AppError(
      502,
      `Could not reach Zarinpal: ${err instanceof Error ? err.message : String(err)}`,
      'GATEWAY_ERROR',
    );
  } finally {
    clearTimeout(timeout);
  }
}

export class ZarinpalGateway implements PaymentGateway {
  readonly name = 'zarinpal';

  constructor(private readonly merchantId: string) {}

  /** The merchant id this instance was built with (used for cache invalidation). */
  merchantIdOf(): string {
    return this.merchantId;
  }

  async createPayment(amount: number, currency: string, description: string) {
    assertConfigured();

    const envelope = await postJson<ZarinpalRequestData>(ZARINPAL_REQUEST_URL, {
      merchant_id: this.merchantId,
      amount,
      currency,
      description,
      callback_url: `${config.publicBaseUrl}/payments/return`,
    });

    if (!envelope.data || typeof envelope.data.authority !== 'string' || envelope.data.authority.length === 0) {
      throw new AppError(
        502,
        `Zarinpal rejected the payment request: ${JSON.stringify(envelope.errors ?? envelope)}`,
        'GATEWAY_ERROR',
      );
    }

    return {
      authority: envelope.data.authority,
      redirectUrl: `${ZARINPAL_STARTPAY_BASE}/${envelope.data.authority}`,
    };
  }

  async verifyPayment(authority: string, amount: number) {
    assertConfigured();

    const envelope = await postJson<ZarinpalVerifyData>(ZARINPAL_VERIFY_URL, {
      merchant_id: this.merchantId,
      authority,
      amount,
    });

    if (!envelope.data) {
      return {
        verified: false,
        raw: { errors: envelope.errors ?? envelope },
      };
    }

    // 100 = verified now; 101 = already verified (idempotent re-verify).
    const verified = envelope.data.code === 100 || envelope.data.code === 101;
    return {
      verified,
      refId: verified && typeof envelope.data.ref_id === 'number' ? String(envelope.data.ref_id) : undefined,
      raw: envelope.data,
    };
  }
}

let gatewayInstance: ZarinpalGateway | null = null;

/** Singleton accessor; rebuilt automatically if the merchant id env changes. */
export function getZarinpalGateway(): ZarinpalGateway {
  if (!gatewayInstance || gatewayInstance.merchantIdOf() !== config.zarinpalMerchantId) {
    gatewayInstance = new ZarinpalGateway(config.zarinpalMerchantId);
  }
  return gatewayInstance;
}
