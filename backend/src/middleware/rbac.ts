import type { RequestHandler } from 'express';
import { forbidden, unauthorized } from '../lib/errors';
import type { AuthUser } from './auth';

/**
 * Role-based access control. Must run after authRequired.
 * Example: roleRequired('ADMIN') or roleRequired('ADMIN', 'SUPERADMIN').
 */
export function roleRequired(...roles: AuthUser['role'][]): RequestHandler {
  return (req, _res, next) => {
    if (!req.user) {
      next(unauthorized('Authentication required'));
      return;
    }
    if (!roles.includes(req.user.role)) {
      next(forbidden('Insufficient permissions'));
      return;
    }
    next();
  };
}
