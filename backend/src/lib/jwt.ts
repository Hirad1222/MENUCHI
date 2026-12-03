import jwt from 'jsonwebtoken';
import { config } from '../config/env';

/**
 * JWT helpers (HS256, 7-day expiry) built on jsonwebtoken and JWT_SECRET.
 */

export interface TokenPayload {
  sub: string;
  role: string;
}

export function signToken(user: { id: string; role: string }): string {
  return jwt.sign({ sub: user.id, role: user.role }, config.jwtSecret, { expiresIn: '7d' });
}

export function verifyToken(token: string): TokenPayload | null {
  try {
    const payload = jwt.verify(token, config.jwtSecret);
    if (typeof payload === 'string' || payload === null || typeof payload !== 'object') {
      return null;
    }
    const sub = (payload as { sub?: unknown }).sub;
    if (typeof sub !== 'string' || sub.length === 0) {
      return null;
    }
    const role = (payload as { role?: unknown }).role;
    return { sub, role: typeof role === 'string' ? role : 'USER' };
  } catch {
    // Invalid signature, expired token, malformed token — all treated the same.
    return null;
  }
}
