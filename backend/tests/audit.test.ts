import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader, createBusiness, createMenu, grantPro, signWebhookBody } from './helpers/api';
import { testDb } from './helpers/fake-prisma';
import type { TxtResolver } from '../src/lib/dns';

const app = testApp();

beforeEach(() => testDb.reset());

function actions(): string[] {
  return testDb.state.auditLogs.map((row) => row.action as string);
}

describe('audit trail', () => {
  it('records user.registration and login events', async () => {
    const user = await registerUser(app, { email: 'audited@example.com' });
    await testDb.settle();

    expect(actions()).toContain('user.registered');
    const row = testDb.state.auditLogs.find((log) => log.action === 'user.registered');
    expect(row?.actorUserId).toBe(user.id);
    expect(row?.entityType).toBe('user');

    await supertest(app)
      .post('/api/auth/login')
      .send({ email: 'audited@example.com', password: 'supersecret1' });
    await testDb.settle();
    expect(actions()).toContain('user.login');
  });

  it('records domain verification success', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id as string);

    const created = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId: menu.id, hostname: 'audited.example.com' });
    expect(created.status).toBe(201);

    const verifyApp = testApp({
      txtResolver: { async resolveTxt() { return [['menuchi-verify=', created.body.dns.value.replace('menuchi-verify=', '')]]; } } as TxtResolver,
    });
    const verify = await supertest(verifyApp)
      .post(`/api/domains/${created.body.id}/verify`)
      .set(authHeader(user.token))
      .send();
    expect(verify.body.verified).toBe(true);

    await testDb.settle();
    expect(actions()).toContain('domain.created');
    expect(actions()).toContain('domain.verified');
    const verified = testDb.state.auditLogs.find((log) => log.action === 'domain.verified');
    expect(verified?.entityId).toBe(created.body.id);
    expect((verified?.metadata as { hostname?: string }).hostname).toBe('audited.example.com');
  });

  it('records successful payment activation from the webhook', async () => {
    const user = await registerUser(app);
    const checkout = await supertest(app)
      .post('/api/subscription/checkout')
      .set(authHeader(user.token))
      .send({ plan: 'PRO_MONTHLY', gateway: 'sandbox' });
    expect(checkout.status).toBe(201);
    const payment = testDb.state.payments.find((p) => p.id === checkout.body.paymentId)!;

    const payload = { eventRef: 'evt-audit', paymentRef: payment.gatewayRef as string, status: 'PAID' };
    const res = await supertest(app)
      .post('/api/payments/webhook')
      .set('Content-Type', 'application/json')
      .set('x-menuchi-signature', signWebhookBody(JSON.stringify(payload)))
      .send(JSON.stringify(payload));
    expect(res.status).toBe(200);

    await testDb.settle();
    expect(actions()).toContain('payment.succeeded');
    const row = testDb.state.auditLogs.find((log) => log.action === 'payment.succeeded');
    expect(row?.entityId).toBe(checkout.body.paymentId);
    expect((row?.metadata as { source?: string }).source).toBe('webhook');
  });

  it('records admin role changes and enforces the SUPERADMIN-only + not-self rules', async () => {
    const superadmin = await registerUser(app);
    const admin = await registerUser(app);
    const target = await registerUser(app);

    // Promote via direct state mutation (test setup, not an API fake).
    const sub = testDb.state.users.find((u) => u.id === superadmin.id)!;
    sub.role = 'SUPERADMIN';

    // ADMIN is not enough for the role PATCH.
    const adminUser = testDb.state.users.find((u) => u.id === admin.id)!;
    adminUser.role = 'ADMIN';
    const forbidden = await supertest(app)
      .patch(`/api/admin/users/${target.id}/role`)
      .set(authHeader(admin.token))
      .send({ role: 'USER' });
    expect(forbidden.status).toBe(403);

    // SUPERADMIN cannot change their own role.
    const selfChange = await supertest(app)
      .patch(`/api/admin/users/${superadmin.id}/role`)
      .set(authHeader(superadmin.token))
      .send({ role: 'USER' });
    expect(selfChange.status).toBe(400);

    // Regular user cannot even list admin resources.
    const userList = await supertest(app).get('/api/admin/users').set(authHeader(target.token));
    expect(userList.status).toBe(403);

    const change = await supertest(app)
      .patch(`/api/admin/users/${target.id}/role`)
      .set(authHeader(superadmin.token))
      .send({ role: 'ADMIN' });
    expect(change.status).toBe(200);
    expect(change.body.role).toBe('ADMIN');

    await testDb.settle();
    expect(actions()).toContain('admin.user.role_changed');
    const row = testDb.state.auditLogs.find((log) => log.action === 'admin.user.role_changed');
    expect(row?.actorUserId).toBe(superadmin.id);
    expect(row?.entityId).toBe(target.id);
  });

  it('exposes paginated admin lists in the {items,total,page,limit} shape', async () => {
    const superadmin = await registerUser(app);
    testDb.state.users.find((u) => u.id === superadmin.id)!.role = 'SUPERADMIN';
    await createBusiness(app, superadmin.token);
    const business = await createBusiness(app, superadmin.token);
    await createMenu(app, superadmin.token, business.id as string, 'Admin Listed Menu');
    grantPro(superadmin.id);
    await supertest(app).post(`/api/menus/${testDb.state.menus[0].id as string}/publish`).set(authHeader(superadmin.token)).send();

    const stats = await supertest(app).get('/api/admin/stats').set(authHeader(superadmin.token));
    expect(stats.status).toBe(200);
    expect(stats.body).toMatchObject({
      users: 1,
      menus: 1,
      publishedMenus: 1,
      domainsVerified: 0,
      paymentsPaidTotalIrr: 0,
      subscriptionsActive: 1,
    });

    const menus = await supertest(app).get('/api/admin/menus?page=1&limit=20').set(authHeader(superadmin.token));
    expect(menus.status).toBe(200);
    expect(menus.body).toMatchObject({ total: 1, page: 1, limit: 20 });
    expect(menus.body.items).toHaveLength(1);
    // The admin panel's DomainsPage requires `domains` on every menu row.
    expect(Array.isArray(menus.body.items[0].domains)).toBe(true);
    expect(menus.body.items[0].domains).toEqual([]);

    const users = await supertest(app).get('/api/admin/users?page=1&limit=20').set(authHeader(superadmin.token));
    expect(users.body.items).toHaveLength(1);
    expect(users.body.items[0]).toMatchObject({ email: superadmin.email, role: 'SUPERADMIN' });

    const audit = await supertest(app).get('/api/admin/audit-logs?page=1&limit=20').set(authHeader(superadmin.token));
    expect(audit.status).toBe(200);
    expect(audit.body.total).toBeGreaterThan(0);
    expect(audit.body.items[0].action).toEqual(expect.any(String));
  });
});
