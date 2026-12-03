import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader, createBusiness, createMenu, grantPro } from './helpers/api';
import { testDb } from './helpers/fake-prisma';
import type { TxtResolver } from '../src/lib/dns';
import type { TlsChecker } from '../src/lib/tls';

const app = testApp();

beforeEach(() => testDb.reset());

async function createMenuWithProducts(name: string): Promise<{ slug: string; menuId: string; user: Awaited<ReturnType<typeof registerUser>> }> {
  const user = await registerUser(app);
  const business = await createBusiness(app, user.token, 'Grand Hotel');
  const menu = await createMenu(app, user.token, business.id as string, name);

  const category = await supertest(app)
    .post(`/api/menus/${menu.id}/categories`)
    .set(authHeader(user.token))
    .send({ name: 'Hot Drinks' });
  expect(category.status).toBe(201);

  const product = await supertest(app)
    .post(`/api/menus/${menu.id}/products`)
    .set(authHeader(user.token))
    .send({ name: 'Espresso', price: 85000, categoryId: category.body.id, isFeatured: true });
  expect(product.status).toBe(201);

  const soldOut = await supertest(app)
    .post(`/api/menus/${menu.id}/products`)
    .set(authHeader(user.token))
    .send({ name: 'Sold Out Cake', price: 120000, isAvailable: false });
  expect(soldOut.status).toBe(201);

  grantPro(user.id);
  const publish = await supertest(app).post(`/api/menus/${menu.id}/publish`).set(authHeader(user.token)).send();
  expect(publish.status).toBe(200);

  return { slug: menu.slug as string, menuId: menu.id as string, user };
}

describe('public menu serving', () => {
  it('serves the published menu JSON with business, categories and products', async () => {
    const { slug } = await createMenuWithProducts('Public JSON Menu');

    const res = await supertest(app).get(`/api/public/${slug}`);
    expect(res.status).toBe(200);
    expect(res.body.menu.name).toBe('Public JSON Menu');
    expect(res.body.business.name).toBe('Grand Hotel');
    expect(res.body.categories).toHaveLength(1);
    expect(res.body.categories[0].name).toBe('Hot Drinks');
    expect(res.body.categories[0].products).toHaveLength(1);
    expect(res.body.categories[0].products[0]).toMatchObject({ name: 'Espresso', price: 85000, isFeatured: true });
    expect(res.body.unassignedProducts).toHaveLength(1);
    expect(res.body.unassignedProducts[0].isAvailable).toBe(false);
  });

  it('serves the standalone HTML page with menu name, JSON-LD and no external resources', async () => {
    const { slug } = await createMenuWithProducts('Public HTML Menu');

    const res = await supertest(app).get(`/public/${slug}`);
    expect(res.status).toBe(200);
    expect(res.headers['content-type']).toContain('text/html');
    expect(res.text).toContain('Public HTML Menu');
    expect(res.text).toContain('Grand Hotel');
    expect(res.text).toContain('application/ld+json');
    expect(res.text).toContain('"@type":"Restaurant"');
    expect(res.text).toContain('data-theme');
    expect(res.text).toContain('dir="rtl"');
    // Sold-out + featured styling hooks present.
    expect(res.text).toContain('sold-out');
    expect(res.text).toContain('featured');
    // No external resources: no remote URLs in src/href attributes.
    expect(res.text).not.toMatch(/src=["']https?:\/\//);
    expect(res.text).not.toMatch(/href=["']https?:\/\//);
  });

  it('404s (JSON and styled HTML) for unpublished or unknown menus', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id as string, 'Hidden Menu');

    const json = await supertest(app).get(`/api/public/${menu.slug}`);
    expect(json.status).toBe(404);
    expect(json.body.error).toEqual(expect.any(String));

    const html = await supertest(app).get(`/public/${menu.slug}`);
    expect(html.status).toBe(404);
    expect(html.headers['content-type']).toContain('text/html');
    expect(html.text).toContain('منو پیدا نشد');

    const unknown = await supertest(app).get('/api/public/never-existed');
    expect(unknown.status).toBe(404);
  });

  it('routes by Host header to a VERIFIED domain\'s menu before the slug lookup', async () => {
    const { menuId, user } = await createMenuWithProducts('Host Routed Menu');

    const domain = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'custom.example.com' });
    expect(domain.status).toBe(201);
    const token = domain.body.dns.value.replace('menuchi-verify=', '');

    // Real verification flow through an injected resolver (no network).
    const verifyApp = testApp({
      txtResolver: { async resolveTxt() { return [['menuchi-verify=', token]]; } } as TxtResolver,
      cnameResolver: { async resolveCname() { return ['menus.example.com']; } },
      tlsChecker: (async () => ({ reachable: true, validUntil: null, issuer: null, error: null })) as TlsChecker,
    });
    const verify = await supertest(verifyApp).post(`/api/domains/${domain.body.id}/verify`).set(authHeader(user.token)).send();
    expect(verify.body.verified).toBe(true);

    // Host-based routing serves the domain's menu regardless of slug.
    const routed = await supertest(app).get('/public/not-a-real-slug').set('Host', 'custom.example.com');
    expect(routed.status).toBe(200);
    expect(routed.text).toContain('Host Routed Menu');

    // Without a matching host, the same URL is a styled 404.
    const miss = await supertest(app).get('/public/not-a-real-slug').set('Host', 'unknown.example.com');
    expect(miss.status).toBe(404);
    expect(miss.text).toContain('منو پیدا نشد');
  });

  it('does not route by Host when the domain is PENDING (isActive=false)', async () => {
    const { menuId, user } = await createMenuWithProducts('Pending Domain Menu');
    const domain = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId, hostname: 'pending-host.example.com' });
    expect(domain.status).toBe(201);

    const res = await supertest(app).get('/public/whatever').set('Host', 'pending-host.example.com');
    expect(res.status).toBe(404);
  });
});
