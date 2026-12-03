import { Router } from 'express';
import { z } from 'zod';
import { asyncHandler } from '../../lib/asyncHandler';
import { validate } from '../../middleware/validate';
import { authRequired } from '../../middleware/auth';
import { isHostnameValid } from '../../lib/hostname';
import { createDomainsService } from './domains.service';
import type { TxtResolver, CnameResolver } from '../../lib/dns';
import type { TlsChecker } from '../../lib/tls';

const createDomainSchema = z.object({
  menuId: z.string().min(1),
  hostname: z
    .string()
    // Trim + lowercase + strip one trailing dot (FQDN notation) BEFORE the
    // format check, so "Menu.Example.COM." normalizes like the service does.
    .transform((value) => value.trim().toLowerCase().replace(/\.$/, ''))
    .refine((value) => isHostnameValid(value), {
      message:
        'hostname must be a valid DNS hostname such as menu.example.com (punycode/xn-- for unicode)',
    }),
});

export interface DomainsRouterDeps {
  txtResolver: TxtResolver;
  cnameResolver: CnameResolver;
  tlsChecker: TlsChecker;
}

/**
 * Dependencies are injected (factory injection) so tests can provide fake DNS
 * resolvers and a fake TLS prober; production uses the real node:dns/tls.
 */
export function createDomainsRouter(deps: DomainsRouterDeps): Router {
  const router = Router();
  const domainsService = createDomainsService(deps);
  // Auth is scoped to the /domains prefix so it never leaks onto other /api
  // routes that fall through to this router.
  router.use('/domains', authRequired);

  router.post(
    '/domains',
    validate(createDomainSchema, 'body'),
    asyncHandler(async (req, res) => {
      const { domain, challenge } = await domainsService.createDomain(req.user!.id, req.body);
      res.status(201).json({
        id: domain.id,
        menuId: domain.menuId,
        hostname: domain.hostname,
        status: domain.status,
        isActive: domain.isActive,
        createdAt: domain.createdAt,
        dns: {
          type: challenge.type,
          name: challenge.name,
          value: challenge.value,
        },
      });
    }),
  );

  router.post(
    '/domains/:id/verify',
    asyncHandler(async (req, res) => {
      const result = await domainsService.verifyDomain(req.user!.id, req.params.id);
      res.json(result);
    }),
  );

  router.get(
    '/domains/:id/status',
    asyncHandler(async (req, res) => {
      const result = await domainsService.getDomainStatus(req.user!.id, req.params.id);
      res.json(result);
    }),
  );

  router.delete(
    '/domains/:id',
    asyncHandler(async (req, res) => {
      const result = await domainsService.deleteDomain(req.user!.id, req.params.id);
      res.json({ ok: true, ...result });
    }),
  );

  return router;
}
