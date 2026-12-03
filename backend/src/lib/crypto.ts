import { createHash, createHmac, randomBytes, timingSafeEqual } from 'node:crypto';

/**
 * Cryptographic helpers used by the payment webhook signature check and
 * domain verification tokens.
 */

export function hmacSha256Hex(secret: string, data: string | Buffer): string {
  return createHmac('sha256', secret).update(data).digest('hex');
}

/**
 * Constant-time string comparison. Both inputs are hashed with SHA-256 first
 * so the comparison length never leaks information about either string.
 */
export function timingSafeEqualVerify(a: string, b: string): boolean {
  const aDigest = createHash('sha256').update(a).digest();
  const bDigest = createHash('sha256').update(b).digest();
  return timingSafeEqual(aDigest, bDigest);
}

/** Hex token of `bytes` random bytes (2 hex chars per byte). */
export function randomToken(bytes = 24): string {
  return randomBytes(bytes).toString('hex');
}
