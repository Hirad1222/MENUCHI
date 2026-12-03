import { Router } from 'express';
import bcrypt from 'bcryptjs';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { signToken } from '../../lib/jwt';
import { unauthorized, conflict } from '../../lib/errors';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { makeAuthLimiter } from '../../middleware/rateLimit';
import { auditService } from '../audit/audit.service';
import { subscriptionStatusAt } from '../../lib/period';

const registerSchema = z.object({
  name: z.string().trim().min(1, 'Name is required').max(80),
  email: z.string().trim().toLowerCase().email('Invalid email address').max(254),
  password: z.string().min(8, 'Password must be at least 8 characters').max(72),
});

const loginSchema = z.object({
  email: z.string().trim().toLowerCase().email('Invalid email address').max(254),
  password: z.string().min(1, 'Password is required').max(72),
});

const BCRYPT_ROUNDS = 10;

function publicUser(user: { id: string; name: string; email: string; role: string }) {
  return { id: user.id, name: user.name, email: user.email, role: user.role };
}

export function createAuthRouter(): Router {
  const router = Router();
  const authLimiter = makeAuthLimiter();

  router.post(
    '/auth/register',
    authLimiter,
    validate(registerSchema, 'body'),
    asyncHandler(async (req, res) => {
      const { name, email, password } = req.body as z.infer<typeof registerSchema>;

      const existing = await prisma.user.findUnique({ where: { email } });
      if (existing) {
        throw conflict('Email already registered', 'EMAIL_TAKEN');
      }

      const passwordHash = await bcrypt.hash(password, BCRYPT_ROUNDS);
      const user = await prisma.user.create({
        data: { name, email, passwordHash, role: 'USER' },
      });

      // Every account starts with an explicit FREE subscription row.
      await prisma.subscription.create({
        data: { userId: user.id, plan: 'FREE', status: 'ACTIVE', currentPeriodStart: new Date() },
      });

      auditService.log({
        actorUserId: user.id,
        action: 'user.registered',
        entityType: 'user',
        entityId: user.id,
        ip: req.ip,
      });

      res.status(201).json({ token: signToken(user), user: publicUser(user) });
    }),
  );

  router.post(
    '/auth/login',
    authLimiter,
    validate(loginSchema, 'body'),
    asyncHandler(async (req, res) => {
      const { email, password } = req.body as z.infer<typeof loginSchema>;

      const user = await prisma.user.findUnique({ where: { email } });
      const passwordMatches = user ? await bcrypt.compare(password, user.passwordHash) : false;
      if (!user || !passwordMatches) {
        // Generic message: never reveal whether the email exists.
        throw unauthorized('Invalid email or password');
      }

      auditService.log({
        actorUserId: user.id,
        action: 'user.login',
        entityType: 'user',
        entityId: user.id,
        ip: req.ip,
      });

      res.json({ token: signToken(user), user: publicUser(user) });
    }),
  );

  router.get(
    '/me',
    authRequired,
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const user = await prisma.user.findUnique({ where: { id: userId } });
      if (!user) {
        throw unauthorized('Invalid or expired token');
      }
      const subscription = await prisma.subscription.findUnique({ where: { userId } });
      res.json({
        ...publicUser(user),
        subscription: subscription
          ? {
              plan: subscription.plan,
              status: subscription.status,
              currentPeriodStart: subscription.currentPeriodStart,
              currentPeriodEnd: subscription.currentPeriodEnd,
              cancelAtPeriodEnd: subscription.cancelAtPeriodEnd,
              effectiveStatus: subscriptionStatusAt(subscription.currentPeriodEnd, new Date()),
            }
          : null,
      });
    }),
  );

  return router;
}

export { registerSchema, loginSchema };
