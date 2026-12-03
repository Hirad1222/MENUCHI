import type { NextFunction, Request, RequestHandler, Response } from 'express';

/**
 * Wraps an async express handler so rejected promises are forwarded to the
 * global error handler via next(err). Express 4 does not catch async throws.
 */
export function asyncHandler(
  fn: (req: Request, res: Response, next: NextFunction) => Promise<unknown> | unknown,
): RequestHandler {
  return (req, res, next) => {
    void Promise.resolve(fn(req, res, next)).catch(next);
  };
}
