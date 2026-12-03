import { prisma } from '../../lib/prisma';
import { notFound, badRequest } from '../../lib/errors';
import type { Prisma } from '@prisma/client';

/**
 * Analytics ingestion + aggregation.
 *
 * Events are recorded ONLY for published menus (unpublished/unknown slugs 404
 * so the public endpoint cannot probe private menus) and aggregated owner-side
 * with PostgreSQL date_trunc for the per-day breakdown.
 */

export type AnalyticsEventType = 'VIEW' | 'PRODUCT_VIEW' | 'CLICK';

export interface RecordEventInput {
  type: AnalyticsEventType;
  productId?: string;
  sessionId?: string;
}

export interface DailyRow {
  date: string;
  views: number;
  productViews: number;
  clicks: number;
}

const DAY_MS = 86_400_000;

/** Record one public analytics event for the published menu with this slug. */
export async function recordMenuEvent(slug: string, input: RecordEventInput): Promise<void> {
  const menu = await prisma.menu.findUnique({ where: { slug } });
  if (!menu || !menu.isPublished) {
    throw notFound('Menu not found');
  }

  if (input.productId !== undefined) {
    const product = await prisma.product.findFirst({
      where: { id: input.productId, menuId: menu.id },
    });
    if (!product) {
      throw badRequest('productId does not belong to this menu');
    }
  }

  await prisma.menuAnalyticsEvent.create({
    data: {
      menuId: menu.id,
      type: input.type,
      productId: input.productId ?? null,
      sessionId: input.sessionId ?? null,
    },
  });
}

/**
 * Owner-facing aggregation for the given menu over the last `days` days:
 * totals, per-day breakdown (PostgreSQL date_trunc via $queryRaw) and the
 * most-interacted products (PRODUCT_VIEW + CLICK).
 */
export async function getMenuAnalytics(menuId: string, days: number) {
  const since = new Date(Date.now() - days * DAY_MS);

  const [views, productViews, clicks] = await Promise.all([
    prisma.menuAnalyticsEvent.count({ where: { menuId, createdAt: { gte: since }, type: 'VIEW' } }),
    prisma.menuAnalyticsEvent.count({ where: { menuId, createdAt: { gte: since }, type: 'PRODUCT_VIEW' } }),
    prisma.menuAnalyticsEvent.count({ where: { menuId, createdAt: { gte: since }, type: 'CLICK' } }),
  ]);

  const byDay = await prisma.$queryRaw<DailyRow[]>`
    SELECT
      to_char(date_trunc('day', "MenuAnalyticsEvent"."createdAt"), 'YYYY-MM-DD') AS date,
      COUNT(*) FILTER (WHERE "MenuAnalyticsEvent"."type" = 'VIEW')::int AS views,
      COUNT(*) FILTER (WHERE "MenuAnalyticsEvent"."type" = 'PRODUCT_VIEW')::int AS "productViews",
      COUNT(*) FILTER (WHERE "MenuAnalyticsEvent"."type" = 'CLICK')::int AS clicks
    FROM "MenuAnalyticsEvent"
    WHERE "MenuAnalyticsEvent"."menuId" = ${menuId}
      AND "MenuAnalyticsEvent"."createdAt" >= ${since}
    GROUP BY 1
    ORDER BY 1 ASC`;

  const topGroups = await prisma.menuAnalyticsEvent.groupBy({
    by: ['productId'],
    where: {
      menuId,
      createdAt: { gte: since },
      type: { in: ['PRODUCT_VIEW', 'CLICK'] },
      productId: { not: null },
    },
    _count: { _all: true },
    orderBy: { _count: { productId: 'desc' } },
    take: 10,
  });

  const products = await prisma.product.findMany({
    where: { menuId },
    select: { id: true, name: true },
  });
  const names = new Map(products.map((p) => [p.id, p.name]));

  const topProducts = topGroups
    .filter((group): group is { productId: string; _count: { _all: number } } => group.productId !== null)
    .map((group) => ({
      productId: group.productId,
      name: names.get(group.productId) ?? null,
      count: Number(group._count._all),
    }));

  return {
    menuId,
    days,
    totals: { views, productViews, clicks },
    byDay,
    topProducts,
  };
}

export type MenuAnalytics = Prisma.PromiseReturnType<typeof getMenuAnalytics>;
