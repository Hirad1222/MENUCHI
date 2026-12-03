import { Router } from 'express';
import type { Request, Response } from 'express';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { config } from '../../config/env';
import { asyncHandler } from '../../lib/asyncHandler';
import { authRequired } from '../../middleware/auth';
import { notFound, unauthorized, badRequest } from '../../lib/errors';
import { hmacSha256Hex, timingSafeEqualVerify } from '../../lib/crypto';
import { auditService } from '../audit/audit.service';
import { applyPaymentSuccess, activateSubscription, markPaymentFailed, selectGateway } from './payments.service';
import { sandboxGateway } from './sandbox';
import { renderSandboxPage } from './sandbox-page';
import { validate } from '../../middleware/validate';
import type { PaymentGateway } from './gateway';

const webhookPayloadSchema = z.object({
  eventRef: z.string().min(1).max(128),
  paymentRef: z.string().min(1).max(128),
  status: z.enum(['PAID', 'FAILED']),
});

const sandboxAuthoritySchema = z.object({
  authority: z.string().min(1).max(128),
});

function sandboxGuard(): void {
  if (!config.paymentsSandbox) {
    throw notFound('Not found');
  }
}

/**
 * POST /api/payments/webhook — PUBLIC gateway webhook.
 *
 * The route is mounted AFTER `express.raw({type: 'application/json'})` and
 * BEFORE `express.json()` in app.ts, so req.body is the raw Buffer and the
 * HMAC-SHA256 signature (header `x-menuchi-signature`) can be verified over
 * the exact bytes the gateway signed. A missing/invalid signature is 401.
 * Idempotency: the unique WebhookEvent(eventRef) ledger guarantees a replayed
 * webhook performs no side effects and answers {duplicate: true}.
 */
async function webhookHandler(req: Request, res: Response): Promise<void> {
  const rawBody = req.body;
  const signatureHeader = req.get('x-menuchi-signature');

  if (!Buffer.isBuffer(rawBody) || !signatureHeader) {
    throw unauthorized('Missing webhook signature');
  }

  const expectedSignature = hmacSha256Hex(config.paymentsWebhookSecret, rawBody);
  if (!timingSafeEqualVerify(signatureHeader.trim().toLowerCase(), expectedSignature)) {
    throw unauthorized('Invalid webhook signature');
  }

  let parsedBody: unknown;
  try {
    parsedBody = JSON.parse(rawBody.toString('utf8'));
  } catch {
    throw badRequest('Webhook body must be valid JSON');
  }
  const payload = webhookPayloadSchema.parse(parsedBody);

  const outcome = await prisma.$transaction(async (tx) => {
    // Idempotency gate: unique eventRef; a P2002 from a concurrent replay is
    // treated as a duplicate without side effects.
    try {
      await tx.webhookEvent.create({
        data: {
          provider: 'menuchi-payments',
          eventRef: payload.eventRef,
          payload: (payload as unknown) as never,
          processedAt: new Date(),
        },
      });
    } catch (err) {
      if ((err as { code?: string }).code === 'P2002') {
        return { duplicate: true as const };
      }
      throw err;
    }

    const payment = await tx.payment.findUnique({ where: { gatewayRef: payload.paymentRef } });
    if (!payment) {
      return { unknownPayment: true as const };
    }

    if (payload.status === 'PAID') {
      const result = await applyPaymentSuccess(tx, payment.id, {
        source: 'webhook',
        refId: payload.paymentRef,
        rawPayload: payload,
      });
      return { paid: true as const, result };
    }

    // FAILED: mark the payment FAILED while it is still PENDING.
    if (payment.status === 'PENDING') {
      await tx.payment.update({ where: { id: payment.id }, data: { status: 'FAILED' } });
    }
    auditService.log({
      actorUserId: payment.userId,
      action: 'payment.failed',
      entityType: 'payment',
      entityId: payment.id,
      metadata: { source: 'webhook', eventRef: payload.eventRef, gateway: payment.gateway },
    });
    return { failed: true as const, paymentId: payment.id };
  });

  if (outcome.duplicate) {
    res.json({ ok: true, duplicate: true });
    return;
  }
  if (outcome.unknownPayment) {
    res.json({ ok: true, processed: false, reason: 'PAYMENT_NOT_FOUND' });
    return;
  }
  if (outcome.paid) {
    res.json({
      ok: true,
      duplicate: false,
      processed: true,
      status: 'PAID',
      activated: outcome.result.activated,
      paymentId: outcome.result.paymentId,
      subscription: {
        id: outcome.result.subscriptionId,
        plan: outcome.result.plan,
        status: 'ACTIVE',
        currentPeriodStart: outcome.result.currentPeriodStart,
        currentPeriodEnd: outcome.result.currentPeriodEnd,
      },
    });
    return;
  }
  res.json({ ok: true, duplicate: false, processed: true, status: 'FAILED', paymentId: outcome.paymentId });
}

/**
 * POST /api/payments/:id/verify — owner-initiated REAL gateway verification.
 * Calls the gateway adapter's verifyPayment (Zarinpal verify.json, or the
 * sandbox record) and either activates the subscription (shared transaction
 * logic with the webhook) or honestly marks the payment FAILED.
 */
async function verifyHandler(req: Request, res: Response): Promise<void> {
  const userId = req.user!.id;
  const payment = await prisma.payment.findUnique({ where: { id: req.params.id } });
  if (!payment || payment.userId !== userId) {
    throw notFound('Payment not found');
  }

  const gateway: PaymentGateway = selectGateway(payment.gateway);
  const verification = await gateway.verifyPayment(payment.authority ?? payment.gatewayRef, payment.amount);

  if (verification.verified) {
    const result = await activateSubscription(payment.id, {
      source: 'verify',
      refId: verification.refId ?? null,
      rawPayload: verification.raw,
    });
    res.json({
      verified: true,
      paymentId: payment.id,
      status: 'PAID',
      refId: verification.refId ?? null,
      subscription: {
        id: result.subscriptionId,
        plan: result.plan,
        status: 'ACTIVE',
        currentPeriodStart: result.currentPeriodStart,
        currentPeriodEnd: result.currentPeriodEnd,
      },
    });
    return;
  }

  await markPaymentFailed(payment.id, verification.raw);
  res.json({
    verified: false,
    paymentId: payment.id,
    status: 'FAILED',
    detail: verification.raw,
  });
}

async function paymentHistoryHandler(req: Request, res: Response): Promise<void> {
  const payments = await prisma.payment.findMany({
    where: { userId: req.user!.id },
    orderBy: { createdAt: 'desc' },
    take: 100,
    select: {
      id: true,
      amount: true,
      currency: true,
      gateway: true,
      authority: true,
      status: true,
      subscriptionId: true,
      createdAt: true,
      verifiedAt: true,
    },
  });
  res.json({ data: payments });
}

async function sandboxConfirmHandler(req: Request, res: Response): Promise<void> {
  sandboxGuard();
  const { authority } = req.body as z.infer<typeof sandboxAuthoritySchema>;
  const confirmed = sandboxGateway.confirmAuthority(authority);
  if (!confirmed) {
    throw notFound('Unknown sandbox authority');
  }
  res.json({ ok: true, authority, state: 'APPROVED' });
}

async function sandboxCancelHandler(req: Request, res: Response): Promise<void> {
  sandboxGuard();
  const { authority } = req.body as z.infer<typeof sandboxAuthoritySchema>;
  const canceled = sandboxGateway.cancelAuthority(authority);
  if (!canceled) {
    throw notFound('Unknown sandbox authority');
  }
  res.json({ ok: true, authority, state: 'CANCELED' });
}

export function createPaymentsRouter(): Router {
  const router = Router();

  // Public webhook (raw body handled at app level).
  router.post('/payments/webhook', asyncHandler(webhookHandler));

  // Sandbox test harness endpoints — only exist when PAYMENTS_SANDBOX=true.
  router.post(
    '/payments/sandbox/confirm',
    validate(sandboxAuthoritySchema, 'body'),
    asyncHandler(sandboxConfirmHandler),
  );
  router.post(
    '/payments/sandbox/cancel',
    validate(sandboxAuthoritySchema, 'body'),
    asyncHandler(sandboxCancelHandler),
  );

  router.post('/payments/:id/verify', authRequired, asyncHandler(verifyHandler));
  router.get('/payments', authRequired, asyncHandler(paymentHistoryHandler));

  return router;
}

/**
 * GET /payments/sandbox.html — the local sandbox test harness page (public,
 * sandbox-gated). Renders the real payment amount/status and Confirm/Cancel
 * actions that drive the actual verify endpoint.
 */
export const sandboxPageHandler = asyncHandler(async (req: Request, res: Response) => {
  if (!config.paymentsSandbox) {
    throw notFound('Not found');
  }
  const paymentId = typeof req.query.paymentId === 'string' ? req.query.paymentId : '';
  const authority = typeof req.query.authority === 'string' ? req.query.authority : '';
  if (!paymentId || !authority) {
    throw badRequest('paymentId and authority query parameters are required');
  }
  const payment = await prisma.payment.findUnique({ where: { id: paymentId } });
  if (!payment || payment.authority !== authority) {
    throw notFound('Payment not found');
  }
  res
    .status(200)
    .type('html')
    .send(
      renderSandboxPage({
        paymentId: payment.id,
        authority,
        amount: payment.amount,
        currency: payment.currency,
        status: payment.status,
        gateway: payment.gateway,
      }),
    );
});

/**
 * GET /payments/return — landing page Zarinpal redirects the user to after
 * the gateway session (callback_url). Real handler: looks the payment up by
 * authority and reports the session state; activation itself still happens
 * exclusively through the webhook or the verify endpoint.
 */
export const paymentReturnHandler = asyncHandler(async (req: Request, res: Response) => {
  const authority = typeof req.query.Authority === 'string' ? req.query.Authority : typeof req.query.authority === 'string' ? req.query.authority : '';
  const gatewayStatus = typeof req.query.Status === 'string' ? req.query.Status : '';

  const payment = authority ? await prisma.payment.findFirst({ where: { authority } }) : null;

  const message = !authority
    ? 'Missing Authority parameter.'
    : !payment
      ? 'No matching payment found for this authority.'
      : payment.status === 'PAID'
        ? 'Payment verified. Your PRO subscription is active.'
        : payment.status === 'FAILED'
          ? 'The payment did not complete. You can start a new checkout from the admin panel.'
          : 'Payment session finished. The subscription activates as soon as the gateway verification completes.';

  const statusLine = payment
    ? `Payment status: ${payment.status}${gatewayStatus ? ` (gateway Status=${gatewayStatus})` : ''}`
    : 'No payment status available.';

  res
    .status(200)
    .type('html')
    .send(`<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="robots" content="noindex"><title>MENUCHI Payment Return</title>
<style>body{font-family:system-ui,sans-serif;background:#0f172a;color:#e2e8f0;display:flex;align-items:center;justify-content:center;min-height:100vh;margin:0}
.card{max-width:480px;margin:16px;background:#1e293b;border:1px solid #334155;border-radius:12px;padding:24px}
h1{font-size:18px;margin:0 0 12px}p{font-size:14px;line-height:1.6}</style></head>
<body><main class="card"><h1>MENUCHI Payment Return</h1>
<p>${message.replace(/[<>&]/g, '')}</p><p>${statusLine.replace(/[<>&]/g, '')}</p>
<p>You can close this window and return to the app.</p></main></body></html>`);
});
