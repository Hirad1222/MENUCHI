import type { RequestHandler } from 'express';
import type { ZodTypeAny } from 'zod';

/**
 * Zod validation middleware. Parses req[source] with the given schema; on
 * failure responds 422 with {error, details}; on success replaces req[source]
 * with the parsed (coerced, defaults applied, unknown keys stripped) value.
 */
export function validate(schema: ZodTypeAny, source: 'body' | 'query' | 'params' = 'body'): RequestHandler {
  return (req, res, next) => {
    const result = schema.safeParse(req[source]);
    if (!result.success) {
      res.status(422).json({
        error: 'Validation failed',
        details: result.error.flatten(),
      });
      return;
    }
    // Express 4 allows reassigning body/query/params; the parsed value
    // (including coerced numbers) replaces the raw input downstream.
    Object.defineProperty(req, source, {
      value: result.data,
      writable: true,
      enumerable: true,
      configurable: true,
    });
    next();
  };
}
