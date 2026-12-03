import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader, createBusiness, createMenu, grantPro } from './helpers/api';
import { testDb } from './helpers/fake-prisma';

const app = testApp();

beforeEach(() => testDb.reset());

describe('menus', () => {
  it('auto-generates a unique slug from the name (with -2 suffix on collision)', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);

    const first = await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'Coffee Shop' });
    expect(first.status).toBe(201);
    expect(first.body.slug).toBe('coffee-shop');

    const second = await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'Coffee Shop' });
    expect(second.status).toBe(201);
    expect(second.body.slug).toBe('coffee-shop-2');

    const third = await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'کافه فارسی' });
    expect(third.status).toBe(201);
    // Non-latin name falls back to the "menu" base.
    expect(third.body.slug).toBe('menu');
  });

  it('rejects an invalid custom slug with 422 and a taken one with 409', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);

    const invalid = await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'X', slug: 'Invalid Slug!' });
    expect(invalid.status).toBe(422);

    await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'Taken', slug: 'taken-slug' });
    const duplicate = await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'Again', slug: 'taken-slug' });
    expect(duplicate.status).toBe(409);
    expect(duplicate.body.code).toBe('SLUG_TAKEN');
  });

  it('returns 404 when another user accesses a menu (no existence leak)', async () => {
    const owner = await registerUser(app);
    const other = await registerUser(app);
    const business = await createBusiness(app, owner.token);
    const menu = await createMenu(app, owner.token, business.id);

    const res = await supertest(app).get(`/api/menus/${menu.id}`).set(authHeader(other.token));
    expect(res.status).toBe(404);

    const put = await supertest(app).put(`/api/menus/${menu.id}`).set(authHeader(other.token)).send({ name: 'Hacked' });
    expect(put.status).toBe(404);

    const del = await supertest(app).delete(`/api/menus/${menu.id}`).set(authHeader(other.token));
    expect(del.status).toBe(404);
  });

  it('refuses publish without an active PRO subscription (402 SUBSCRIPTION_REQUIRED)', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id);

    const res = await supertest(app).post(`/api/menus/${menu.id}/publish`).set(authHeader(user.token)).send();
    expect(res.status).toBe(402);
    expect(res.body.error).toBe('PRO subscription required');
    expect(res.body.code).toBe('SUBSCRIPTION_REQUIRED');
    expect(testDb.state.menus.find((m) => m.id === menu.id)?.isPublished).toBe(false);
  });

  it('publishes with an ACTIVE PRO period and unpublishes on request', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id);
    grantPro(user.id);

    const publish = await supertest(app).post(`/api/menus/${menu.id}/publish`).set(authHeader(user.token)).send();
    expect(publish.status).toBe(200);
    expect(publish.body.isPublished).toBe(true);
    expect(publish.body.publishedAt).toEqual(expect.any(String));

    const stored = testDb.state.menus.find((m) => m.id === menu.id);
    expect(stored?.isPublished).toBe(true);
    expect(stored?.publishedAt).toBeInstanceOf(Date);

    const unpublish = await supertest(app).post(`/api/menus/${menu.id}/unpublish`).set(authHeader(user.token)).send();
    expect(unpublish.status).toBe(200);
    expect(unpublish.body.isPublished).toBe(false);
    expect(unpublish.body.publishedAt).toBeNull();
  });

  it('also refuses publish when the PRO period already ended', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id);
    grantPro(user.id, -1); // period ended yesterday

    const res = await supertest(app).post(`/api/menus/${menu.id}/publish`).set(authHeader(user.token)).send();
    expect(res.status).toBe(402);
    expect(res.body.code).toBe('SUBSCRIPTION_REQUIRED');
  });

  it('lists own menus with category/product counts and updates/deletes', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id, 'Listed Menu');
    await supertest(app)
      .post(`/api/menus/${menu.id}/categories`)
      .set(authHeader(user.token))
      .send({ name: 'Drinks' });

    const list = await supertest(app).get('/api/menus').set(authHeader(user.token));
    expect(list.status).toBe(200);
    const row = list.body.data.find((m: { id: string }) => m.id === menu.id);
    expect(row).toBeDefined();
    expect(row._count).toEqual({ categories: 1, products: 0 });

    const update = await supertest(app)
      .put(`/api/menus/${menu.id}`)
      .set(authHeader(user.token))
      .send({ name: 'Renamed Menu' });
    expect(update.status).toBe(200);
    expect(update.body.name).toBe('Renamed Menu');

    const del = await supertest(app).delete(`/api/menus/${menu.id}`).set(authHeader(user.token));
    expect(del.status).toBe(200);
    expect(del.body.ok).toBe(true);
    expect(testDb.state.menus.find((m) => m.id === menu.id)).toBeUndefined();
  });

  it('rejects menu creation for a business the caller does not own', async () => {
    const owner = await registerUser(app);
    const attacker = await registerUser(app);
    const business = await createBusiness(app, owner.token);

    const res = await supertest(app)
      .post('/api/menus')
      .set(authHeader(attacker.token))
      .send({ businessId: business.id, name: 'Stolen' });
    expect(res.status).toBe(404);
  });
});
