/**
 * Payment gateway abstraction.
 *
 * The backend talks to gateways exclusively through this interface, so the
 * real provider (Zarinpal) and the local test harness (sandbox) are fully
 * interchangeable and honestly fail when unavailable.
 */

export interface PaymentGateway {
  /** Machine name persisted on Payment.gateway ('zarinpal' | 'sandbox'). */
  readonly name: string;

  /**
   * Start a payment session at the gateway.
   * Returns the gateway authority (opaque reference) and the URL the user
   * must be redirected to. Throws an AppError when the gateway cannot start
   * a session — never fakes success.
   */
  createPayment(
    amount: number,
    currency: string,
    description: string,
  ): Promise<{ authority: string; redirectUrl: string }>;

  /**
   * Ask the gateway whether a payment was actually completed. Implementations
   * MUST perform the real verification call (or, for the sandbox adapter,
   * consult their in-memory record) and never guess.
   */
  verifyPayment(
    authority: string,
    amount: number,
  ): Promise<{ verified: boolean; refId?: string; raw: unknown }>;
}

/**
 * Optional capability of the sandbox adapter: build the redirect URL once the
 * payment row exists (the sandbox page needs the paymentId in the URL).
 */
export interface PaymentRedirectDecorator {
  redirectFor(authority: string, paymentId: string): string;
}

export function isPaymentRedirectDecorator(gateway: unknown): gateway is PaymentGateway & PaymentRedirectDecorator {
  return (
    typeof gateway === 'object' &&
    gateway !== null &&
    typeof (gateway as { redirectFor?: unknown }).redirectFor === 'function'
  );
}
