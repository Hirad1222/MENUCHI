import { Router } from 'express';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { config } from '../../config/env';
import { subscriptionStatusAt } from '../../lib/period';
import { PLAN_CATALOG } from './plans';

const checkoutSchema = z.object({
  plan: z.literal('PRO_MONTHLY'),
  gateway: z.enum(['zarinpal', 'sandbox']),
});

export function createSubscriptionsRouter(): Router {
  const router = Router();
  router.use(authRequired);

  router.get(
    '/',
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const subscription = await prisma.subscription.findUnique({ where: { userId } });
      res.json({
        subscription: subscription
          ? {
              id: subscription.id,
              plan: subscription.plan,
              status: subscription.status,
              currentPeriodStart: subscription.currentPeriodStart,
              currentPeriodEnd: subscription.currentPeriodEnd,
              cancelAtPeriodEnd: subscription.cancelAtPeriodEnd,
              effectiveStatus: subscriptionStatusAt(subscription.currentPeriodEnd, new Date()),
            }
          : null,
        planCatalog: PLAN_CATALOG,
      });
    }),
  );

  router.post(
    '/checkout',
    validate(checkoutSchema, 'body'),
    asyncHandler(async (req, res) => {
      // Import lazily to avoid a circular import between the two modules.
      const { selectGateway } = await import('../payments/payments.service');
      const { randomToken } = await import('../../lib/crypto');

      const { plan, gateway } = req.body as z.infer<typeof checkoutSchema>;
      const amount = config.monthlyPriceIrr;

      // selectGateway fails honestly (503 PAYMENT_GATEWAY_NOT_CONFIGURED for
      // unconfigured zarinpal; 400 when sandbox is disabled) before any row is
      // created — it never pretends a gateway is available.
      const adapter = selectGateway(gateway);

      const payment = await prisma.payment.create({
        data: {
          userId: req.user!.id,
          amount,
          currency: 'IRR',
          gateway: adapter.name,
          gatewayRef: randomToken(16),
          status: 'PENDING',
        },
      });

      let authority: string;
      let redirectUrl: string;
      try {
        const created = await adapter.createPayment(
          amount,
          'IRR',
          `MENUCHI ${plan} subscription (${payment.gatewayRef})`,
        );
        authority = created.authority;
        redirectUrl = created.redirectUrl;
      } catch (err) {
        // The gateway rejected the session start: the payment can never be
        // completed, so mark it FAILED instead of leaving a dangling PENDING.
        await prisma.payment
          .update({ where: { id: payment.id }, data: { status: 'FAILED' } })
          .catch(() => undefined);
        throw err;
      }

      const updated = await prisma.payment.update({
        where: { id: payment.id },
        data: { authority },
      });

      // The sandbox adapter can embed the paymentId into its redirect URL
      // (needed by the local /payments/sandbox.html test harness page).
      if ('redirectFor' in adapter && typeof adapter.redirectFor === 'function') {
        redirectUrl = adapter.redirectFor(authority, updated.id);
      }

      res.status(201).json({
        paymentId: updated.id,
        amount: updated.amount,
        currency: updated.currency,
        redirectUrl,
        status: updated.status,
      });
    }),
  );

  return router;
}
