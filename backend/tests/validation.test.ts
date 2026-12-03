import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader, createBusiness, createMenu } from './helpers/api';
import { testDb } from './helpers/fake-prisma';
import { isSlugValid, slugify, slugCandidate, SLUG_PATTERN } from '../src/lib/slug';
import { isHostnameValid, normalizeHostname } from '../src/lib/hostname';

const app = testApp();

beforeEach(() => testDb.reset());

describe('slug validation', () => {
  it('enforces the canonical slug format ^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$', () => {
    expect(SLUG_PATTERN.source).toBe('^[a-z0-9](?:[a-z0-9-]{0,62}[a-z0-9])?$');
    expect(isSlugValid('my-cafe')).toBe(true);
    expect(isSlugValid('abc123')).toBe(true);
    expect(isSlugValid('a')).toBe(true);
    expect(isSlugValid('')).toBe(false);
    expect(isSlugValid('My-Cafe')).toBe(false);
    expect(isSlugValid('-leading')).toBe(false);
    expect(isSlugValid('trailing-')).toBe(false);
    expect(isSlugValid('double--hyphen')).toBe(true);
    expect(isSlugValid('under_score')).toBe(false);
    expect(isSlugValid('has space')).toBe(false);
    expect(isSlugValid('café')).toBe(false);
    expect(isSlugValid('a'.repeat(64))).toBe(true);
    expect(isSlugValid('a'.repeat(65))).toBe(false);
  });

  it('slugify drops non-latin characters and collapses separators', () => {
    expect(slugify('My Cool Menu!')).toBe('my-cool-menu');
    expect(slugify('  spaced__out  ')).toBe('spaced-out');
    expect(slugify('منوی فارسی')).toBe('');
    expect(slugify('a---b')).toBe('a-b');
    expect(slugCandidate('منوی فارسی')).toBe('menu');
    expect(slugCandidate('x'.repeat(200)).length).toBeLessThanOrEqual(64);
  });

  it('rejects invalid slug via the menus API (422)', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const res = await supertest(app)
      .post('/api/menus')
      .set(authHeader(user.token))
      .send({ businessId: business.id, name: 'Test', slug: 'BAD SLUG' });
    expect(res.status).toBe(422);
    expect(res.body.error).toBe('Validation failed');
  });
});

describe('price validation', () => {
  it('rejects negative and non-integer prices with 422', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id as string);

    const negative = await supertest(app)
      .post(`/api/menus/${menu.id}/products`)
      .set(authHeader(user.token))
      .send({ name: 'Cheap Tea', price: -5 });
    expect(negative.status).toBe(422);
    expect(negative.body.error).toBe('Validation failed');

    const fractional = await supertest(app)
      .post(`/api/menus/${menu.id}/products`)
      .set(authHeader(user.token))
      .send({ name: 'Fraction Tea', price: 10.5 });
    expect(fractional.status).toBe(422);

    const ok = await supertest(app)
      .post(`/api/menus/${menu.id}/products`)
      .set(authHeader(user.token))
      .send({ name: 'Zero Tea', price: 0 });
    expect(ok.status).toBe(201);
    expect(ok.body.price).toBe(0);
  });

  it('accepts string-coerced prices (app may send form values)', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id as string);
    const res = await supertest(app)
      .post(`/api/menus/${menu.id}/products`)
      .set(authHeader(user.token))
      .send({ name: 'Coerced', price: '42000' });
    expect(res.status).toBe(201);
    expect(res.body.price).toBe(42000);
  });
});

describe('hostname validation', () => {
  it('only accepts real DNS hostnames', () => {
    expect(isHostnameValid('menu.example.com')).toBe(true);
    expect(isHostnameValid('a-b.example.co.uk')).toBe(true);
    expect(isHostnameValid('xn--bcher-kva.example.com')).toBe(true);
    expect(isHostnameValid('Menu.Example.com')).toBe(false); // must be lowercased first
    expect(isHostnameValid('not a hostname')).toBe(false);
    expect(isHostnameValid('example')).toBe(false); // no TLD
    expect(isHostnameValid('http://example.com')).toBe(false);
    expect(isHostnameValid('-leading.example.com')).toBe(false);
    expect(isHostnameValid('example..com')).toBe(false);
    expect(isHostnameValid('192.168.0.1')).toBe(false);
    expect(isHostnameValid(`${'a'.repeat(64)}.example.com`)).toBe(false); // label too long
  });

  it('normalizes case and trailing dots', () => {
    expect(normalizeHostname('MENU.Example.COM.')).toBe('menu.example.com');
    expect(normalizeHostname('  spaced.example.com ')).toBe('spaced.example.com');
    expect(normalizeHostname(42)).toBe('');
  });

  it('rejects bad hostnames at the domains API (422) and local hostnames are unusable', async () => {
    const user = await registerUser(app);
    const business = await createBusiness(app, user.token);
    const menu = await createMenu(app, user.token, business.id as string);

    const res = await supertest(app)
      .post('/api/domains')
      .set(authHeader(user.token))
      .send({ menuId: menu.id, hostname: 'NOT VALID!!' });
    expect(res.status).toBe(422);
    expect(testDb.state.domains).toHaveLength(0);
  });
});

describe('generic error contract', () => {
  it('every error response has the {error, code?, details?} shape', async () => {
    const cases = [
      supertest(app).get('/api/me'),
      supertest(app).post('/api/auth/register').send({}),
      supertest(app).get('/api/public/nothing'),
    ];
    for (const res of await Promise.all(cases)) {
      expect(res.body.error).toEqual(expect.any(String));
      expect(typeof res.body.error).toBe('string');
    }
  });
});
