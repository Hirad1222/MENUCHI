import type { Request, RequestHandler } from 'express';
import { prisma } from '../lib/prisma';
import { verifyToken } from '../lib/jwt';
import { unauthorized } from '../lib/errors';
import { asyncHandler } from '../lib/asyncHandler';

/**
 * Bearer-token authentication. The token is verified and the user is loaded
 * fresh from the database on every request, so role changes and deletions
 * take effect immediately instead of living for the token lifetime.
 */

export type UserRole = 'USER' | 'ADMIN' | 'SUPERADMIN';

export interface AuthUser {
  id: string;
  role: UserRole;
}

declare global {
  // eslint-disable-next-line @typescript-eslint/no-namespace
  namespace Express {
    interface Request {
      user?: AuthUser;
    }
  }
}

export const authRequired: RequestHandler = asyncHandler(async (req: Request, _res, next) => {
  const header = req.headers.authorization;
  if (!header || !header.startsWith('Bearer ')) {
    throw unauthorized('Missing bearer token');
  }
  const token = header.slice(7).trim();
  const payload = verifyToken(token);
  if (!payload) {
    throw unauthorized('Invalid or expired token');
  }
  const user = await prisma.user.findUnique({ where: { id: payload.sub } });
  if (!user) {
    throw unauthorized('Invalid or expired token');
  }
  req.user = { id: user.id, role: user.role };
  next();
});
