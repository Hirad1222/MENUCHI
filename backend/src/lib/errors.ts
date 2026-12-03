/**
 * Typed application errors with an HTTP status and a machine-readable code.
 * The global error handler serializes these directly to the client.
 */
export class AppError extends Error {
  readonly status: number;
  readonly code: string;

  constructor(status: number, message: string, code = 'ERROR') {
    super(message);
    this.name = 'AppError';
    this.status = status;
    this.code = code;
  }
}

export const notFound = (message = 'Resource not found'): AppError =>
  new AppError(404, message, 'NOT_FOUND');

export const forbidden = (message = 'Forbidden'): AppError =>
  new AppError(403, message, 'FORBIDDEN');

export const unauthorized = (message = 'Unauthorized'): AppError =>
  new AppError(401, message, 'UNAUTHORIZED');

export const badRequest = (message = 'Bad request'): AppError =>
  new AppError(400, message, 'BAD_REQUEST');

export const paymentRequired = (message = 'PRO subscription required'): AppError =>
  new AppError(402, message, 'SUBSCRIPTION_REQUIRED');

export const conflict = (message = 'Resource already exists', code = 'CONFLICT'): AppError =>
  new AppError(409, message, code);
