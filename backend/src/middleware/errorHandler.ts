import type { NextFunction, Request, Response } from 'express';
import { ZodError } from 'zod';
import { AppError } from '../lib/errors';
import { logger } from '../lib/logger';
import { config } from '../config/env';

interface ErrorLike {
  code?: unknown;
  status?: unknown;
  type?: unknown;
  message?: unknown;
  stack?: unknown;
}

function isUniqueConstraintError(err: unknown): boolean {
  const e = err as ErrorLike;
  return e !== null && typeof e === 'object' && e.code === 'P2002';
}

/**
 * Global error handler — always registered last.
 *
 * AppError    -> its HTTP status, message and machine-readable code.
 * ZodError    -> 422 {error: "Validation failed", details}.
 * P2002       -> 409 conflict (unique constraint violation).
 * body-parser -> 4xx for malformed bodies.
 * anything else -> 500 with a generic message; details go to the log only,
 *                  and the stack is never leaked in production.
 */
export function errorHandler(err: unknown, req: Request, res: Response, _next: NextFunction): void {
  if (res.headersSent) {
    _next(err as Error);
    return;
  }

  if (err instanceof AppError) {
    res.status(err.status).json({ error: err.message, code: err.code });
    return;
  }

  if (err instanceof ZodError) {
    res.status(422).json({ error: 'Validation failed', details: err.flatten() });
    return;
  }

  if (isUniqueConstraintError(err)) {
    res.status(409).json({ error: 'Resource already exists', code: 'CONFLICT' });
    return;
  }

  const e = err as ErrorLike;
  const status = typeof e?.status === 'number' ? e.status : undefined;
  const type = typeof e?.type === 'string' ? e.type : '';
  if (typeof status === 'number' && status >= 400 && status < 500 && type.startsWith('entity')) {
    // body-parser errors (malformed JSON, oversized payloads)
    res.status(status).json({ error: 'Invalid request body', code: 'INVALID_BODY' });
    return;
  }

  logger.error(
    {
      err: err instanceof Error ? { message: err.message, stack: err.stack } : err,
      path: req.path,
      method: req.method,
    },
    'Unhandled error',
  );

  res.status(500).json({
    error: 'Internal server error',
    code: 'INTERNAL',
    ...(config.isProduction ? {} : { stack: typeof e?.stack === 'string' ? e.stack : undefined }),
  });
}
