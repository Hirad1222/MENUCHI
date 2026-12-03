import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader, createBusiness, createMenu } from './helpers/api';
import { testDb } from './helpers/fake-prisma';
import type { TxtResolver, CnameResolver } from '../src/lib/dns';
import type { TlsChecker } from '../src/lib/tls';

const app = testApp();

/** Build an app whose DNS/TLS probes are fully in-memory. */
function appWithFakeDns(options: { txtRecords?: Record<string, string[]>; txtError?: Error } = {}) {
  const txtResolver: TxtResolver = {
    async resolveTxt(name: string) {
      if (options.txtError) throw options.txtError;
      return options.txtRecords?.[name] ?? [];
    },
  };
  const cnameResolver: CnameResolver = {
    async resolveCname() {
      return ['menus.example.com'];
    },
  };
  const tlsChecker: TlsChecker = async () => ({
    reachable: true,
    validUntil: new Date(Date.now() + 90 * 86_400_000).toISOString(),
    issuer: "Let's Encrypt",
    error: null,
  });
  return testApp({ txtResolver, cnameResolver, tlsChecker });
}

async function createMenuFor(token: string, userId: string): Promise<string> {
  const business = await createBusiness(app, token);
  const menu = await createMenu(app, token, business.id as string);
  return menu.id as string;
}

beforeEach(() => testDb.reset());

describe('domains', () => {
  it('creates a PENDING domain with the TXT challenge name/value (token = 48 hex chars)', async () => {
    const user = await registerUser(app);
    const menuId = await createMenuFor(user.token, user.id);

    const res = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'Menu.Example.COM.' }); // mixed case + trailing dot is normalized
    expect(res.status).toBe(201);
    expect(res.body.hostname).toBe('menu.example.com');
    expect(res.body.status).toBe('PENDING');
    expect(res.body.isActive).toBe(false);
    expect(res.body.dns.name).toBe('_menuchi-verify.menu.example.com');
    expect(res.body.dns.value).toMatch(/^menuchi-verify=[0-9a-f]{48}$/);

    const row = testDb.state.domains.find((d) => d.hostname === 'menu.example.com');
    expect(row).toBeDefined();
    expect(row?.status).toBe('PENDING');
    expect(row?.token).toHaveLength(48);
    expect(testDb.state.domainVerificationChallenges).toHaveLength(1);
    expect(testDb.state.domainVerificationChallenges[0].name).toBe('_menuchi-verify.menu.example.com');
    expect(testDb.state.domainVerificationChallenges[0].value).toBe(`menuchi-verify=${row?.token}`);
  });

  it('answers 409 when the hostname is already bound — even for another user', async () => {
    const owner = await registerUser(app);
    const other = await registerUser(app);
    const menuId = await createMenuFor(owner.token, owner.id);
    const otherMenuId = await createMenuFor(other.token, other.id);

    await supertest(app)
      .post('/api/domains')
      .set(authHeader(owner.token))
      .send({ menuId, hostname: 'taken.example.com' });

    const duplicate = await supertest(app)
      .post('/api/domains')
      .set(authHeader(other.token))
      .send({ menuId: otherMenuId, hostname: 'taken.example.com' });
    expect(duplicate.status).toBe(409);
    expect(duplicate.body.code).toBe('HOSTNAME_TAKEN');
  });

  it('refuses a menu the caller does not own (404) and invalid hostnames (422)', async () => {
    const owner = await registerUser(app);
    const attacker = await registerUser(app);
    const menuId = await createMenuFor(owner.token, owner.id);

    const notOwned = await supertest(app)
      .post('/api/domains')
      .set(authHeader(attacker.token))
      .send({ menuId, hostname: 'steal.example.com' });
    expect(notOwned.status).toBe(404);

    const bad = await supertest(app)
      .post('/api/domains')
      .set(authHeader(owner.token))
      .send({ menuId, hostname: 'not a hostname!!' });
    expect(bad.status).toBe(422);
  });

  it('VERIFIES for real when the TXT record matches, and stores verifiedAt + isActive', async () => {
    const user = await registerUser(app);
    const menuId = await createMenuFor(user.token, user.id);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'verify.example.com' });
    const domainId = created.body.id;
    const token = created.body.dns.value.replace('menuchi-verify=', '');

    const app2 = appWithFakeDns({ txtRecords: { '_menuchi-verify.verify.example.com': [['menuchi-verify=', token]] } });
    // Recreate the row in the second app's store? No — same in-memory db singleton.
    const verify = await supertest(app2).post(`/api/domains/${domainId}/verify`).set(authHeader(user.token)).send();
    expect(verify.status).toBe(200);
    expect(verify.body).toMatchObject({ verified: true, status: 'VERIFIED', hostname: 'verify.example.com' });
    expect(verify.body.verifiedAt).toEqual(expect.any(String));
    expect(verify.body.isActive).toBe(true);

    const row = testDb.state.domains.find((d) => d.id === domainId);
    expect(row?.status).toBe('VERIFIED');
    expect(row?.isActive).toBe(true);
    expect(row?.verifiedAt).toBeInstanceOf(Date);
    expect(row?.lastError).toBeNull();

    await testDb.settle();
    expect(testDb.state.auditLogs.some((log) => log.action === 'domain.verified' && log.entityId === domainId)).toBe(true);
  });

  it('NEVER fakes success: no matching TXT keeps the domain PENDING', async () => {
    const user = await registerUser(app);
    const menuId = await createMenuFor(user.token, user.id);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'pending.example.com' });
    const domainId = created.body.id;

    const app2 = appWithFakeDns({ txtRecords: { '_menuchi-verify.pending.example.com': [['some-other-value']] } });
    const verify = await supertest(app2).post(`/api/domains/${domainId}/verify`).set(authHeader(user.token)).send();
    expect(verify.status).toBe(200);
    expect(verify.body.verified).toBe(false);
    expect(verify.body.status).toBe('PENDING');
    expect(verify.body.lastCheckedAt).toEqual(expect.any(String));
    expect(verify.body.message).toContain('menuchi-verify=');

    const row = testDb.state.domains.find((d) => d.id === domainId);
    expect(row?.status).toBe('PENDING');
    expect(row?.isActive).toBe(false);
    expect(row?.lastCheckedAt).toBeInstanceOf(Date);
    expect(row?.lastError).toEqual(expect.any(String));
  });

  it('reports resolver failures honestly (DNS error keeps PENDING)', async () => {
    const user = await registerUser(app);
    const menuId = await createMenuFor(user.token, user.id);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'broken.example.com' });
    const domainId = created.body.id;

    const app2 = appWithFakeDns({ txtError: new Error('ENOTFOUND') });
    const verify = await supertest(app2).post(`/api/domains/${domainId}/verify`).set(authHeader(user.token)).send();
    expect(verify.status).toBe(200);
    expect(verify.body.verified).toBe(false);
    expect(verify.body.status).toBe('PENDING');
    expect(verify.body.message).toContain('DNS lookup');
  });

  it('returns the full status shape with dns + live tls probe sections', async () => {
    const user = await registerUser(app);
    const menuId = await createMenuFor(user.token, user.id);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'status.example.com' });
    const domainId = created.body.id;
    const token = created.body.dns.value;

    const app2 = appWithFakeDns({ txtRecords: { '_menuchi-verify.status.example.com': [[token]] } });
    await supertest(app2).post(`/api/domains/${domainId}/verify`).set(authHeader(user.token)).send();

    const status = await supertest(app2).get(`/api/domains/${domainId}/status`).set(authHeader(user.token)).send();
    expect(status.status).toBe(200);
    expect(status.body).toMatchObject({
      id: domainId,
      status: 'VERIFIED',
      hostname: 'status.example.com',
      menuId,
      active: true,
    });
    expect(status.body.dns).toMatchObject({
      txtName: '_menuchi-verify.status.example.com',
      txtExpectedValue: token,
      txtFound: true,
      cnameFound: true,
    });
    expect(status.body.dns.cnameExpected).toBe('status.example.com -> menus.example.com');
    expect(status.body.tls).toMatchObject({ reachable: true, issuer: "Let's Encrypt", error: null });
    expect(status.body.tls.validUntil).toEqual(expect.any(String));
  });

  it('answers 404 for other users on verify and status', async () => {
    const owner = await registerUser(app);
    const other = await registerUser(app);
    const menuId = await createMenuFor(owner.token, owner.id);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(owner.token))
      .send({ menuId, hostname: 'private.example.com' });
    const domainId = created.body.id;

    const verify = await supertest(app).post(`/api/domains/${domainId}/verify`).set(authHeader(other.token)).send();
    expect(verify.status).toBe(404);

    const status = await supertest(app).get(`/api/domains/${domainId}/status`).set(authHeader(other.token)).send();
    expect(status.status).toBe(404);

    const del = await supertest(app).delete(`/api/domains/${domainId}`).set(authHeader(other.token)).send();
    expect(del.status).toBe(404);
  });

  it('deletes a domain owned by the caller', async () => {
    const owner = await registerUser(app);
    const menuId = await createMenuFor(owner.token, owner.id);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(owner.token))
      .send({ menuId, hostname: 'delete-me.example.com' });
    const domainId = created.body.id;

    const del = await supertest(app).delete(`/api/domains/${domainId}`).set(authHeader(owner.token)).send();
    expect(del.status).toBe(200);
    expect(del.body.ok).toBe(true);
    expect(testDb.state.domains.find((d) => d.id === domainId)).toBeUndefined();
    expect(testDb.state.domainVerificationChallenges).toHaveLength(0);
  });
});
