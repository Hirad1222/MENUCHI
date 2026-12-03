import { createHmac } from 'node:crypto';
import supertest from 'supertest';
import type { Express } from 'express';
import { buildApp } from '../../src/app';
import type { BuildAppOptions } from '../../src/app';
import { testDb } from './fake-prisma';

export { buildApp };

/** Default test app: rate limiting off so request volume never flakes. */
export function testApp(options: BuildAppOptions = {}): Express {
  return buildApp({ rateLimit: false, ...options });
}

export function authHeader(token: string): Record<string, string> {
  return { Authorization: `Bearer ${token}` };
}

export interface TestUser {
  token: string;
  id: string;
  email: string;
  name: string;
  role: string;
}

let userCounter = 0;

/** Register a fresh user through the real API and return token + id. */
export async function registerUser(app: Express, overrides: Partial<{ name: string; email: string; password: string }> = {}): Promise<TestUser> {
  userCounter += 1;
  const payload = {
    name: `Test User ${userCounter}`,
    email: overrides.email ?? `user-${userCounter}-${Math.random().toString(36).slice(2, 8)}@example.com`,
    password: overrides.password ?? 'supersecret1',
    ...overrides,
  };
  const res = await supertest(app).post('/api/auth/register').send(payload);
  if (res.status !== 201) {
    throw new Error(`registerUser failed: ${res.status} ${JSON.stringify(res.body)}`);
  }
  return { token: res.body.token, id: res.body.user.id, email: res.body.user.email, name: res.body.user.name, role: res.body.user.role };
}

export async function createBusiness(app: Express, token: string, name = 'Test Business'): Promise<Record<string, unknown>> {
  const res = await supertest(app).post('/api/businesses').set(authHeader(token)).send({ name });
  if (res.status !== 201) {
    throw new Error(`createBusiness failed: ${res.status} ${JSON.stringify(res.body)}`);
  }
  return res.body as Record<string, unknown>;
}

export async function createMenu(app: Express, token: string, businessId: string, name = 'Test Menu'): Promise<Record<string, unknown>> {
  const res = await supertest(app).post('/api/menus').set(authHeader(token)).send({ businessId, name });
  if (res.status !== 201) {
    throw new Error(`createMenu failed: ${res.status} ${JSON.stringify(res.body)}`);
  }
  return res.body as Record<string, unknown>;
}

/** Flip the user's existing FREE subscription row to an active PRO period. */
export function grantPro(userId: string, daysAhead = 31): void {
  const sub = testDb.state.subscriptions.find((row) => row.userId === userId);
  if (!sub) throw new Error(`grantPro: no subscription row for user ${userId}`);
  sub.plan = 'PRO_MONTHLY';
  sub.status = 'ACTIVE';
  sub.currentPeriodStart = new Date();
  sub.currentPeriodEnd = new Date(Date.now() + daysAhead * 86_400_000);
  sub.cancelAtPeriodEnd = false;
}

export interface PublishedMenu {
  businessId: string;
  menuId: string;
  slug: string;
  user: TestUser;
}

/** Business + PRO + published menu in one go. */
export async function createPublishedMenu(app: Express, menuName = 'Cafe Test'): Promise<PublishedMenu> {
  const user = await registerUser(app);
  const business = await createBusiness(app, user.token);
  const menu = await createMenu(app, user.token, business.id as string, menuName);
  grantPro(user.id);
  const res = await supertest(app).post(`/api/menus/${menu.id as string}/publish`).set(authHeader(user.token)).send();
  if (res.status !== 200) {
    throw new Error(`publish failed: ${res.status} ${JSON.stringify(res.body)}`);
  }
  return { businessId: business.id as string, menuId: menu.id as string, slug: menu.slug as string, user };
}

/** HMAC-SHA256 signature over the exact raw webhook body bytes. */
export function signWebhookBody(rawBody: string): string {
  return createHmac('sha256', 'test-only-webhook-secret').update(rawBody).digest('hex');
}
