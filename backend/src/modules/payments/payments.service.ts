import { prisma } from '../../lib/prisma';
import { AppError, notFound, badRequest } from '../../lib/errors';
import { extendPeriod } from '../../lib/period';
import { auditService } from '../audit/audit.service';
import { config } from '../../config/env';
import type { Prisma } from '@prisma/client';
import { getZarinpalGateway, merchantConfigured } from './zarinpal';
import { sandboxGateway } from './sandbox';
import type { PaymentGateway } from './gateway';

/**
 * Payment/subscription activation pipeline.
 *
 * This is the ONLY path that activates PRO subscriptions:
 *   1. POST /api/payments/webhook (HMAC-signed gateway webhook), or
 *   2. POST /api/payments/:id/verify (owner-initiated gateway verification).
 * There is deliberately no client "assert paid" endpoint.
 */

export const PAYMENT_GATEWAYS = ['zarinpal', 'sandbox'] as const;

/** Resolve the gateway adapter for a stored/selected gateway name. */
export function selectGateway(name: string): PaymentGateway {
  if (name === 'zarinpal') {
    if (!merchantConfigured()) {
      throw new AppError(
        503,
        'Zarinpal is not configured: set ZARINPAL_MERCHANT_ID in the environment. ' +
          'See docs/PAYMENT_SETUP.md (repository) or backend/README.md (Payments section).',
        'PAYMENT_GATEWAY_NOT_CONFIGURED',
      );
    }
    return getZarinpalGateway();
  }
  if (name === 'sandbox') {
    if (!config.paymentsSandbox) {
      throw badRequest('Sandbox gateway is disabled (PAYMENTS_SANDBOX is not "true")');
    }
    return sandboxGateway;
  }
  throw badRequest(`Unknown payment gateway "${name}"`);
}

export interface PaymentSuccessInput {
  source: 'webhook' | 'verify';
  refId?: string | null;
  rawPayload?: unknown;
}

export interface PaymentSuccessResult {
  paymentId: string;
  status: 'PAID';
  activated: boolean;
  subscriptionId: string;
  plan: 'PRO_MONTHLY';
  currentPeriodStart: Date;
  currentPeriodEnd: Date;
}

/**
 * Shared transactional activation logic used by both the webhook and the
 * verify endpoint. Marks the payment PAID (only when it was PENDING), then
 * upserts the user's subscription extending 30 days from
 * max(now, previous period end), links the payment to the subscription and
 * writes an audit log entry.
 */
export async function applyPaymentSuccess(
  tx: Prisma.TransactionClient,
  paymentId: string,
  input: PaymentSuccessInput,
): Promise<PaymentSuccessResult> {
  const payment = await tx.payment.findUnique({ where: { id: paymentId } });
  if (!payment) {
    throw notFound('Payment not found');
  }

  const now = new Date();
  const wasPending = payment.status === 'PENDING';

  if (wasPending) {
    await tx.payment.update({
      where: { id: payment.id },
      data: {
        status: 'PAID',
        verifiedAt: now,
        rawPayload: (input.rawPayload ?? undefined) as Prisma.InputJsonValue | undefined,
      },
    });
  } else if (payment.status !== 'PAID') {
    // FAILED / CANCELED / REFUNDED payments must never activate anything.
    throw new AppError(409, 'Payment is not in a payable state', 'PAYMENT_NOT_PAYABLE');
  }

  const previous = await tx.subscription.findUnique({ where: { userId: payment.userId } });
  const currentPeriodEnd = extendPeriod(previous?.currentPeriodEnd ?? null, now);

  const subscription = await tx.subscription.upsert({
    where: { userId: payment.userId },
    update: {
      plan: 'PRO_MONTHLY',
      status: 'ACTIVE',
      currentPeriodStart: now,
      currentPeriodEnd,
      cancelAtPeriodEnd: false,
    },
    create: {
      userId: payment.userId,
      plan: 'PRO_MONTHLY',
      status: 'ACTIVE',
      currentPeriodStart: now,
      currentPeriodEnd,
    },
  });

  await tx.payment.update({
    where: { id: payment.id },
    data: { subscriptionId: subscription.id },
  });

  auditService.log({
    actorUserId: payment.userId,
    action: 'payment.succeeded',
    entityType: 'payment',
    entityId: payment.id,
    metadata: {
      source: input.source,
      gateway: payment.gateway,
      amount: payment.amount,
      currency: payment.currency,
      refId: input.refId ?? null,
      subscriptionId: subscription.id,
      currentPeriodEnd,
    },
  });

  return {
    paymentId: payment.id,
    status: 'PAID',
    activated: wasPending,
    subscriptionId: subscription.id,
    plan: 'PRO_MONTHLY',
    currentPeriodStart: now,
    currentPeriodEnd,
  };
}

/** Activate a subscription for an already-created payment (opens a transaction). */
export function activateSubscription(paymentId: string, input: PaymentSuccessInput) {
  return prisma.$transaction((tx) => applyPaymentSuccess(tx, paymentId, input));
}

/** Mark a payment FAILED (only meaningful while PENDING). */
export async function markPaymentFailed(paymentId: string, rawPayload?: unknown) {
  const payment = await prisma.payment.findUnique({ where: { id: paymentId } });
  if (!payment) {
    throw notFound('Payment not found');
  }
  if (payment.status === 'PENDING') {
    await prisma.payment.update({
      where: { id: paymentId },
      data: { status: 'FAILED', rawPayload: (rawPayload ?? undefined) as Prisma.InputJsonValue | undefined },
    });
  }
  auditService.log({
    actorUserId: payment.userId,
    action: 'payment.failed',
    entityType: 'payment',
    entityId: payment.id,
    metadata: { gateway: payment.gateway, amount: payment.amount },
  });
  return prisma.payment.findUnique({ where: { id: paymentId } });
}
