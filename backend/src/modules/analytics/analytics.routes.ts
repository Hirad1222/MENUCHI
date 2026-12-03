import { Router } from 'express';
import { z } from 'zod';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { makePublicEventLimiter } from '../../middleware/rateLimit';
import { getOwnedMenu } from '../menus/menus.service';
import { getMenuAnalytics, recordMenuEvent } from './analytics.service';

const eventSchema = z.object({
  type: z.enum(['VIEW', 'PRODUCT_VIEW', 'CLICK']),
  productId: z.string().min(1).max(64).optional(),
  sessionId: z.string().min(1).max(128).optional(),
});

const analyticsQuerySchema = z.object({
  days: z.coerce.number().int().min(1).max(365).default(30),
});

export function createAnalyticsRouter(): Router {
  const router = Router();

  // POST /api/public/:slug/events — public ingestion with its own rate limit.
  router.post(
    '/public/:slug/events',
    makePublicEventLimiter(),
    validate(eventSchema, 'body'),
    asyncHandler(async (req, res) => {
      await recordMenuEvent(req.params.slug, req.body as z.infer<typeof eventSchema>);
      res.status(201).json({ recorded: true });
    }),
  );

  // GET /api/analytics/:menuId?days=30 — owner-only aggregation.
  router.get(
    '/analytics/:menuId',
    authRequired,
    validate(analyticsQuerySchema, 'query'),
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.menuId, req.user!.id);
      const { days } = (req as unknown as { query: z.infer<typeof analyticsQuerySchema> }).query;
      const result = await getMenuAnalytics(menu.id, days);
      res.json(result);
    }),
  );

  return router;
}
