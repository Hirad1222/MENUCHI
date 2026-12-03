import { Router } from 'express';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { auditService } from '../audit/audit.service';
import { notFound, paymentRequired, conflict } from '../../lib/errors';
import { isSlugValid } from '../../lib/slug';
import { isProActive } from '../../lib/period';
import { createMenu, getOwnedMenu } from './menus.service';

const createMenuSchema = z.object({
  businessId: z.string().min(1),
  name: z.string().trim().min(1, 'Name is required').max(120),
  slug: z
    .string()
    .trim()
    .max(64)
    .refine((value) => value === '' || isSlugValid(value), {
      message: 'slug must match ^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$',
    })
    .optional(),
  description: z.string().trim().max(2000).optional(),
});

const updateMenuSchema = z.object({
  name: z.string().trim().min(1).max(120).optional(),
  description: z.string().trim().max(2000).optional(),
  slug: z
    .string()
    .trim()
    .max(64)
    .refine((value) => isSlugValid(value), {
      message: 'slug must match ^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$',
    })
    .optional(),
});

export function createMenusRouter(): Router {
  const router = Router();
  router.use(authRequired);

  router.post(
    '/',
    validate(createMenuSchema, 'body'),
    asyncHandler(async (req, res) => {
      const input = req.body as z.infer<typeof createMenuSchema>;
      if (input.slug !== undefined && input.slug === '') {
        delete input.slug;
      }
      const menu = await createMenu(req.user!.id, input);
      res.status(201).json(menu);
    }),
  );

  router.get(
    '/',
    asyncHandler(async (req, res) => {
      const userId = req.user!.id;
      const businesses = await prisma.business.findMany({
        where: { ownerId: userId },
        select: { id: true },
      });
      const menus = await prisma.menu.findMany({
        where: { businessId: { in: businesses.map((b) => b.id) } },
        include: { _count: { select: { categories: true, products: true } } },
        orderBy: { createdAt: 'desc' },
      });
      res.json({ data: menus });
    }),
  );

  router.get(
    '/:id',
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.id, req.user!.id);
      const withCounts = await prisma.menu.findUnique({
        where: { id: menu.id },
        include: {
          business: { select: { id: true, name: true } },
          _count: { select: { categories: true, products: true, domains: true } },
        },
      });
      res.json(withCounts);
    }),
  );

  router.put(
    '/:id',
    validate(updateMenuSchema, 'body'),
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.id, req.user!.id);
      const data = req.body as z.infer<typeof updateMenuSchema>;

      if (data.slug !== undefined && data.slug !== menu.slug) {
        const taken = await prisma.menu.findUnique({ where: { slug: data.slug } });
        if (taken) {
          throw conflict('Slug already in use', 'SLUG_TAKEN');
        }
      }

      const updated = await prisma.menu.update({ where: { id: menu.id }, data });
      res.json(updated);
    }),
  );

  router.delete(
    '/:id',
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.id, req.user!.id);
      // Categories, products, domains and analytics events cascade in the schema.
      await prisma.menu.delete({ where: { id: menu.id } });
      auditService.log({
        actorUserId: req.user!.id,
        action: 'menu.deleted',
        entityType: 'menu',
        entityId: menu.id,
        ip: req.ip,
      });
      res.json({ ok: true, id: menu.id });
    }),
  );

  router.post(
    '/:id/publish',
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.id, req.user!.id);

      const subscription = await prisma.subscription.findUnique({
        where: { userId: req.user!.id },
      });
      if (!isProActive(subscription, new Date())) {
        throw paymentRequired('PRO subscription required');
      }

      const now = new Date();
      const updated = await prisma.menu.update({
        where: { id: menu.id },
        data: menu.isPublished ? {} : { isPublished: true, publishedAt: now },
      });

      auditService.log({
        actorUserId: req.user!.id,
        action: 'menu.published',
        entityType: 'menu',
        entityId: menu.id,
        metadata: { slug: menu.slug },
        ip: req.ip,
      });

      res.json({
        id: updated.id,
        businessId: updated.businessId,
        name: updated.name,
        slug: updated.slug,
        isPublished: updated.isPublished,
        publishedAt: updated.publishedAt,
      });
    }),
  );

  router.post(
    '/:id/unpublish',
    asyncHandler(async (req, res) => {
      const menu = await getOwnedMenu(req.params.id, req.user!.id);
      const updated = await prisma.menu.update({
        where: { id: menu.id },
        data: { isPublished: false, publishedAt: null },
      });
      auditService.log({
        actorUserId: req.user!.id,
        action: 'menu.unpublished',
        entityType: 'menu',
        entityId: menu.id,
        metadata: { slug: menu.slug },
        ip: req.ip,
      });
      res.json({
        id: updated.id,
        businessId: updated.businessId,
        name: updated.name,
        slug: updated.slug,
        isPublished: updated.isPublished,
        publishedAt: updated.publishedAt,
      });
    }),
  );

  return router;
}
