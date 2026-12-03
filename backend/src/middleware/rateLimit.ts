import rateLimit from 'express-rate-limit';

/**
 * Rate limiters (express-rate-limit v7). Factories rather than singletons so
 * every buildApp() gets fresh stores (tests build many apps).
 */

const standardOptions = {
  standardHeaders: true,
  legacyHeaders: false,
};

/** Global limiter: 300 requests / 15 minutes per IP. */
export function makeGlobalLimiter() {
  return rateLimit({
    windowMs: 15 * 60 * 1000,
    limit: 300,
    ...standardOptions,
    message: { error: 'Too many requests, please try again later', code: 'RATE_LIMITED' },
  });
}

/** Auth endpoints: 20 attempts / 15 minutes per IP (brute-force protection). */
export function makeAuthLimiter() {
  return rateLimit({
    windowMs: 15 * 60 * 1000,
    limit: 20,
    ...standardOptions,
    message: { error: 'Too many authentication attempts, please try again later', code: 'RATE_LIMITED' },
  });
}

/** Public analytics events: 60 events / minute per IP (spam protection). */
export function makePublicEventLimiter() {
  return rateLimit({
    windowMs: 60 * 1000,
    limit: 60,
    ...standardOptions,
    message: { error: 'Too many events, please slow down', code: 'RATE_LIMITED' },
  });
}
