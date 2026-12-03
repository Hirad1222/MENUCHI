import { prisma } from '../../lib/prisma';
import { notFound, conflict, badRequest } from '../../lib/errors';
import { auditService } from '../audit/audit.service';
import { isHostnameValid, normalizeHostname } from '../../lib/hostname';
import { randomToken } from '../../lib/crypto';
import type { TxtResolver, CnameResolver } from '../../lib/dns';
import type { TlsChecker } from '../../lib/tls';
import { getOwnedMenu } from '../menus/menus.service';
import { config } from '../../config/env';

/**
 * Custom-domain system with REAL verification. Nothing here ever fakes
 * success: a domain becomes VERIFIED only when its TXT record, resolved
 * through the injected TxtResolver, contains the expected challenge value.
 */

export const TXT_PREFIX = '_menuchi-verify.';
export const TXT_VALUE_PREFIX = 'menuchi-verify=';

export interface DomainsServiceDeps {
  txtResolver: TxtResolver;
  cnameResolver: CnameResolver;
  tlsChecker: TlsChecker;
}

export interface CreateDomainInput {
  menuId: string;
  hostname: string;
}

export function createDomainsService(deps: DomainsServiceDeps) {
  async function getOwnedDomain(domainId: string, userId: string) {
    const domain = await prisma.domain.findUnique({
      where: { id: domainId },
      include: { menu: { include: { business: true } } },
    });
    if (!domain || domain.menu.business.ownerId !== userId) {
      throw notFound('Domain not found');
    }
    return domain;
  }

  function challengeFor(hostname: string, token: string) {
    return {
      type: 'TXT',
      name: `${TXT_PREFIX}${hostname}`,
      value: `${TXT_VALUE_PREFIX}${token}`,
    };
  }

  return {
    async createDomain(userId: string, input: CreateDomainInput) {
      const hostname = normalizeHostname(input.hostname);
      if (!isHostnameValid(hostname)) {
        throw badRequest(
          'hostname must be a valid DNS hostname (lowercase, dot-separated labels, alphabetic TLD). Unicode domains must be provided in punycode (xn--...) form.',
        );
      }

      // Ownership of the target menu is checked here (404 for other users).
      const menu = await getOwnedMenu(input.menuId, userId);

      // Duplicate-binding prevention: a hostname can be bound at most once,
      // regardless of who owns the other binding.
      const existing = await prisma.domain.findUnique({ where: { hostname } });
      if (existing) {
        throw conflict('Hostname is already bound to a menu', 'HOSTNAME_TAKEN');
      }

      const token = randomToken(24);
      const domain = await prisma.domain.create({
        data: {
          menuId: menu.id,
          hostname,
          token,
          status: 'PENDING',
          isActive: false,
        },
      });
      const challenge = challengeFor(hostname, token);
      await prisma.domainVerificationChallenge.create({
        data: { domainId: domain.id, type: challenge.type, name: challenge.name, value: challenge.value },
      });

      auditService.log({
        actorUserId: userId,
        action: 'domain.created',
        entityType: 'domain',
        entityId: domain.id,
        metadata: { hostname, menuId: menu.id },
      });

      return { domain, challenge };
    },

    /**
     * REAL DNS verification. Resolves TXT records for
     * `_menuchi-verify.<hostname>` and marks the domain VERIFIED only when the
     * expected `menuchi-verify=<token>` value is present. Otherwise the domain
     * stays PENDING and the failure is recorded honestly.
     */
    async verifyDomain(userId: string, domainId: string) {
      const domain = await getOwnedDomain(domainId, userId);
      const now = new Date();
      const txtName = `${TXT_PREFIX}${domain.hostname}`;
      const expectedValue = `${TXT_VALUE_PREFIX}${domain.token}`;

      let txtFound = false;
      let failureMessage = 'TXT record not found';

      try {
        const records = await deps.txtResolver.resolveTxt(txtName);
        txtFound = records.some((chunks) => {
          const joined = chunks
            .map((chunk) => chunk.trim())
            .filter((chunk) => chunk.length > 0)
            .join('');
          return joined === expectedValue || joined.includes(expectedValue);
        });
        if (!txtFound) {
          failureMessage = `TXT record ${txtName} does not contain the expected value`;
        }
      } catch (err) {
        // NXDOMAIN / SERVFAIL / resolver timeout — verified stays false.
        failureMessage = `DNS lookup for ${txtName} failed: ${err instanceof Error ? err.message : String(err)}`;
      }

      if (!txtFound) {
        const updated = await prisma.domain.update({
          where: { id: domain.id },
          data: { lastCheckedAt: now, lastError: failureMessage },
        });
        return {
          verified: false,
          status: updated.status,
          hostname: updated.hostname,
          lastCheckedAt: updated.lastCheckedAt,
          isActive: updated.isActive,
          message: `${failureMessage}. Verification requires the TXT record ${txtName} with value "${expectedValue}".`,
        };
      }

      const updated = await prisma.domain.update({
        where: { id: domain.id },
        data: {
          status: 'VERIFIED',
          verifiedAt: now,
          lastCheckedAt: now,
          lastError: null,
          isActive: true,
        },
      });

      auditService.log({
        actorUserId: userId,
        action: 'domain.verified',
        entityType: 'domain',
        entityId: domain.id,
        metadata: { hostname: domain.hostname, menuId: domain.menuId },
      });

      return {
        verified: true,
        status: updated.status,
        hostname: updated.hostname,
        verifiedAt: updated.verifiedAt,
        isActive: updated.isActive,
        message: 'Domain verified successfully.',
      };
    },

    /**
     * Live status report: TXT presence, CNAME target match and a real TLS
     * probe, all resolved at request time through the injected resolvers.
     */
    async getDomainStatus(userId: string, domainId: string) {
      const domain = await getOwnedDomain(domainId, userId);
      const txtName = `${TXT_PREFIX}${domain.hostname}`;
      const expectedValue = `${TXT_VALUE_PREFIX}${domain.token}`;
      const cnameTarget = config.publicMenuBaseDomain;

      let txtFound = false;
      try {
        const records = await deps.txtResolver.resolveTxt(txtName);
        txtFound = records.some((chunks) => chunks.join('').includes(expectedValue));
      } catch {
        txtFound = false;
      }

      let cnameFound = false;
      try {
        const cnames = await deps.cnameResolver.resolveCname(domain.hostname);
        cnameFound = cnames.some((target) => target === cnameTarget);
      } catch {
        cnameFound = false;
      }

      const tls = await deps.tlsChecker(domain.hostname);

      return {
        id: domain.id,
        status: domain.status,
        hostname: domain.hostname,
        menuId: domain.menuId,
        verifiedAt: domain.verifiedAt,
        lastCheckedAt: new Date(),
        active: domain.isActive,
        dns: {
          txtName,
          txtExpectedValue: expectedValue,
          txtFound,
          cnameExpected: `${domain.hostname} -> ${cnameTarget}`,
          cnameFound,
        },
        tls,
        challenges: [{ type: 'TXT', name: txtName, value: expectedValue }],
      };
    },

    async deleteDomain(userId: string, domainId: string) {
      const domain = await getOwnedDomain(domainId, userId);
      // Challenges cascade via the schema.
      await prisma.domain.delete({ where: { id: domain.id } });
      auditService.log({
        actorUserId: userId,
        action: 'domain.deleted',
        entityType: 'domain',
        entityId: domain.id,
        metadata: { hostname: domain.hostname },
      });
      return { id: domain.id, hostname: domain.hostname };
    },

    /** Host-based routing: find the VERIFIED+active domain bound to a host. */
    async findActiveDomainForHost(hostname: string) {
      return prisma.domain.findFirst({
        where: { hostname, status: 'VERIFIED', isActive: true },
        include: {
          menu: {
            include: {
              business: true,
              categories: { orderBy: { displayOrder: 'asc' } },
              products: { orderBy: { displayOrder: 'asc' } },
            },
          },
        },
      });
    },
  };
}

export type DomainsService = ReturnType<typeof createDomainsService>;
