import { z } from 'zod';

/**
 * Shared pagination contract for admin list endpoints:
 * query params `page` (1-based) and `limit` (default 20, max 100).
 * Responses are shaped { items: [...], total: number, page, limit }.
 */

export const listQuerySchema = z.object({
  page: z.coerce.number().int().min(1).default(1),
  limit: z.coerce.number().int().min(1).max(100).default(20),
});

export interface ListQuery {
  page: number;
  limit: number;
}

export function skipFor(query: ListQuery): number {
  return (query.page - 1) * query.limit;
}

export function pageEnvelope<T>(items: T[], total: number, query: ListQuery) {
  return { items, total, page: query.page, limit: query.limit };
}
