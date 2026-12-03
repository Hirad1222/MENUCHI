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

async function createPublishedMenuWithProduct() {
  const user = await registerUser(app);
  const business = await createBusiness(app, user.token);
  const menu = await createMenu(app, user.token, business.id as string, 'Analytics Menu');
  const product = await supertest(app)
    .post(`/api/menus/${menu.id}/products`)
    .set(authHeader(user.token))
    .send({ name: 'Tea', price: 20000 });
  expect(product.status).toBe(201);
  grantPro(user.id);
  const publish = await supertest(app).post(`/api/menus/${menu.id}/publish`).set(authHeader(user.token)).send();
  expect(publish.status).toBe(200);
  return { user, menuId: menu.id as string, slug: menu.slug as string, productId: product.body.id as string };
}

describe('analytics', () => {
  it('records public events for a published menu and 404s for unpublished ones', async () => {
    const { slug, productId } = await createPublishedMenuWithProduct();

    const view = await supertest(app)
      .post(`/api/public/${slug}/events`)
      .send({ type: 'VIEW', sessionId: 'sess-1' });
    expect(view.status).toBe(201);
    expect(view.body).toEqual({ recorded: true });

    const productView = await supertest(app)
      .post(`/api/public/${slug}/events`)
      .send({ type: 'PRODUCT_VIEW', productId, sessionId: 'sess-1' });
    expect(productView.status).toBe(201);

    const click = await supertest(app)
      .post(`/api/public/${slug}/events`)
      .send({ type: 'CLICK', productId, sessionId: 'sess-1' });
    expect(click.status).toBe(201);
    expect(testDb.state.menuAnalyticsEvents).toHaveLength(3);

    // Unpublished menu: honest 404, nothing recorded.
    const otherUser = await registerUser(app);
    const otherBusiness = await createBusiness(app, otherUser.token);
    const otherMenu = await createMenu(app, otherUser.token, otherBusiness.id as string);
    const hidden = await supertest(app)
      .post(`/api/public/${otherMenu.slug}/events`)
      .send({ type: 'VIEW' });
    expect(hidden.status).toBe(404);
    expect(testDb.state.menuAnalyticsEvents).toHaveLength(3);
  });

  it('rejects events with a productId that does not belong to the menu (400) and bad payloads (422)', async () => {
    const { slug } = await createPublishedMenuWithProduct();

    const foreignProduct = await supertest(app)
      .post(`/api/public/${slug}/events`)
      .send({ type: 'CLICK', productId: 'no-such-product' });
    expect(foreignProduct.status).toBe(400);

    const badType = await supertest(app)
      .post(`/api/public/${slug}/events`)
      .send({ type: 'SCROLL' });
    expect(badType.status).toBe(422);
  });

  it('aggregates totals, byDay (date_trunc) and topProducts for the owner', async () => {
    const { menuId, slug, productId, user } = await createPublishedMenuWithProduct();

    await supertest(app).post(`/api/public/${slug}/events`).send({ type: 'VIEW', sessionId: 's' });
    await supertest(app).post(`/api/public/${slug}/events`).send({ type: 'VIEW', sessionId: 's2' });
    await supertest(app).post(`/api/public/${slug}/events`).send({ type: 'PRODUCT_VIEW', productId });
    await supertest(app).post(`/api/public/${slug}/events`).send({ type: 'CLICK', productId });

    const res = await supertest(app).get(`/api/analytics/${menuId}`).set(authHeader(user.token));
    expect(res.status).toBe(200);
    expect(res.body.menuId).toBe(menuId);
    expect(res.body.days).toBe(30);
    expect(res.body.totals).toEqual({ views: 2, productViews: 1, clicks: 1 });

    expect(Array.isArray(res.body.byDay)).toBe(true);
    expect(res.body.byDay.length).toBeGreaterThanOrEqual(1);
    const day = res.body.byDay[0];
    expect(day.date).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(day).toEqual({ date: expect.any(String), views: 2, productViews: 1, clicks: 1 });

    expect(res.body.topProducts).toHaveLength(1);
    expect(res.body.topProducts[0]).toMatchObject({ productId, name: 'Tea', count: 2 });
  });

  it('honors the days query parameter and rejects out-of-range values', async () => {
    const { menuId, user } = await createPublishedMenuWithProduct();

    const seven = await supertest(app).get(`/api/analytics/${menuId}?days=7`).set(authHeader(user.token));
    expect(seven.status).toBe(200);
    expect(seven.body.days).toBe(7);

    const tooMany = await supertest(app).get(`/api/analytics/${menuId}?days=400`).set(authHeader(user.token));
    expect(tooMany.status).toBe(422);
  });

  it('enforces ownership (404 for other users, 401 anonymous)', async () => {
    const { menuId } = await createPublishedMenuWithProduct();
    const other = await registerUser(app);

    const otherUser = await supertest(app).get(`/api/analytics/${menuId}`).set(authHeader(other.token));
    expect(otherUser.status).toBe(404);

    const anonymous = await supertest(app).get(`/api/analytics/${menuId}`);
    expect(anonymous.status).toBe(401);
  });
});
