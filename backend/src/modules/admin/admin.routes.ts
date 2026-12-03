import { Router } from 'express';
import { z } from 'zod';
import { prisma } from '../../lib/prisma';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired, type AuthUser } from '../../middleware/auth';
import { roleRequired } from '../../middleware/rbac';
import { notFound, badRequest } from '../../lib/errors';
import { listQuerySchema, skipFor, pageEnvelope, type ListQuery } from '../../lib/pagination';
import { auditService } from '../audit/audit.service';

/**
 * Admin panel API. Every route requires a valid JWT with at least the ADMIN
 * role; changing roles is reserved for SUPERADMIN and users can never change
 * their own role (so an admin cannot accidentally lock themselves out of
 * superuser, and a demoted admin cannot re-promote themselves).
 *
 * List endpoints follow the platform pagination contract:
 * { items: [...], total, page, limit }.
 */

const roleSchema = z.object({
  role: z.enum(['USER', 'ADMIN', 'SUPERADMIN']),
});

export function createAdminRouter(): Router {
  const router = Router();
  router.use('/admin', authRequired, roleRequired('ADMIN', 'SUPERADMIN'));

  // GET /api/admin/stats — platform counters for the dashboard.
  router.get(
    '/admin/stats',
    asyncHandler(async (_req, res) => {
      const [users, menus, publishedMenus, domainsVerified, paidAggregate, subscriptionsActive] = await Promise.all([
        prisma.user.count(),
        prisma.menu.count(),
        prisma.menu.count({ where: { isPublished: true } }),
        prisma.domain.count({ where: { status: 'VERIFIED' } }),
        prisma.payment.aggregate({ _sum: { amount: true }, where: { status: 'PAID' } }),
        prisma.subscription.count({ where: { status: 'ACTIVE' } }),
      ]);
      res.json({
        users,
        menus,
        publishedMenus,
        domainsVerified,
        paymentsPaidTotalIrr: paidAggregate._sum.amount ?? 0,
        subscriptionsActive,
      });
    }),
  );

  // GET /api/admin/users?page&limit — paginated user directory.
  router.get(
    '/admin/users',
    validate(listQuerySchema, 'query'),
    asyncHandler(async (req, res) => {
      const query = (req as unknown as { query: ListQuery }).query;
      const [items, total] = await Promise.all([
        prisma.user.findMany({
          orderBy: { createdAt: 'desc' },
          skip: skipFor(query),
          take: query.limit,
          select: { id: true, name: true, email: true, role: true, createdAt: true },
        }),
        prisma.user.count(),
      ]);
      res.json(pageEnvelope(items, total, query));
    }),
  );

  // PATCH /api/admin/users/:id/role — SUPERADMIN only; cannot change own role.
  router.patch(
    '/admin/users/:id/role',
    authRequired,
    roleRequired('SUPERADMIN'),
    validate(roleSchema, 'body'),
    asyncHandler(async (req, res) => {
      const actor: AuthUser = req.user!;
      const { role } = req.body as z.infer<typeof roleSchema>;

      const target = await prisma.user.findUnique({ where: { id: req.params.id } });
      if (!target) {
        throw notFound('User not found');
      }
      if (target.id === actor.id) {
        throw badRequest('You cannot change your own role');
      }

      const updated = await prisma.user.update({
        where: { id: target.id },
        data: { role },
        select: { id: true, name: true, email: true, role: true },
      });

      auditService.log({
        actorUserId: actor.id,
        action: 'admin.user.role_changed',
        entityType: 'user',
        entityId: target.id,
        metadata: { from: target.role, to: role },
        ip: req.ip,
      });

      res.json(updated);
    }),
  );

  // GET /api/admin/menus?page&limit — every menu row carries its bound domains
  // (the admin panel's DomainsPage derives the domain table from this).
  router.get(
    '/admin/menus',
    validate(listQuerySchema, 'query'),
    asyncHandler(async (req, res) => {
      const query = (req as unknown as { query: ListQuery }).query;
      const [items, total] = await Promise.all([
        prisma.menu.findMany({
          orderBy: { createdAt: 'desc' },
          skip: skipFor(query),
          take: query.limit,
          include: {
            business: { select: { id: true, name: true, owner: { select: { id: true, name: true, email: true } } } },
            domains: { select: { id: true, hostname: true, status: true, isActive: true, createdAt: true } },
            _count: { select: { categories: true, products: true } },
          },
        }),
        prisma.menu.count(),
      ]);
      res.json(pageEnvelope(items, total, query));
    }),
  );

  // GET /api/admin/payments?page&limit — payment ledger.
  router.get(
    '/admin/payments',
    validate(listQuerySchema, 'query'),
    asyncHandler(async (req, res) => {
      const query = (req as unknown as { query: ListQuery }).query;
      const [items, total] = await Promise.all([
        prisma.payment.findMany({
          orderBy: { createdAt: 'desc' },
          skip: skipFor(query),
          take: query.limit,
          select: {
            id: true,
            amount: true,
            currency: true,
            gateway: true,
            gatewayRef: true,
            status: true,
            verifiedAt: true,
            createdAt: true,
            userId: true,
            user: { select: { id: true, email: true, name: true } },
          },
        }),
        prisma.payment.count(),
      ]);
      res.json(pageEnvelope(items, total, query));
    }),
  );

  // GET /api/admin/audit-logs?page&limit — newest-first audit trail.
  router.get(
    '/admin/audit-logs',
    validate(listQuerySchema, 'query'),
    asyncHandler(async (req, res) => {
      const query = (req as unknown as { query: ListQuery }).query;
      const [items, total] = await Promise.all([
        prisma.auditLog.findMany({
          orderBy: { createdAt: 'desc' },
          skip: skipFor(query),
          take: query.limit,
          include: { actor: { select: { id: true, email: true, name: true } } },
        }),
        prisma.auditLog.count(),
      ]);
      res.json(pageEnvelope(items, total, query));
    }),
  );

  return router;
}
