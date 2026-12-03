import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader } from './helpers/api';
import { testDb } from './helpers/fake-prisma';

const app = testApp();

beforeEach(() => testDb.reset());

describe('auth', () => {
  it('rejects invalid registration payloads with 422', async () => {
    const missingFields = await supertest(app).post('/api/auth/register').send({});
    expect(missingFields.status).toBe(422);
    expect(missingFields.body.error).toBe('Validation failed');
    expect(missingFields.body.details).toBeDefined();

    const shortPassword = await supertest(app)
      .post('/api/auth/register')
      .send({ name: 'A', email: 'a@example.com', password: 'short' });
    expect(shortPassword.status).toBe(422);

    const badEmail = await supertest(app)
      .post('/api/auth/register')
      .send({ name: 'A', email: 'not-an-email', password: 'longenough1' });
    expect(badEmail.status).toBe(422);
  });

  it('registers and logs in, returning token + user', async () => {
    const register = await supertest(app)
      .post('/api/auth/register')
      .send({ name: 'Menu Owner', email: 'owner@example.com', password: 'password123' });
    expect(register.status).toBe(201);
    expect(register.body.token).toEqual(expect.any(String));
    expect(register.body.user).toMatchObject({ name: 'Menu Owner', email: 'owner@example.com', role: 'USER' });
    expect(Object.keys(register.body.user).sort()).toEqual(['email', 'id', 'name', 'role']);

    const login = await supertest(app)
      .post('/api/auth/login')
      .send({ email: 'owner@example.com', password: 'password123' });
    expect(login.status).toBe(200);
    expect(login.body.token).toEqual(expect.any(String));
    expect(login.body.user.id).toBe(register.body.user.id);

    // Lowercase normalization of emails.
    const loginUpper = await supertest(app)
      .post('/api/auth/login')
      .send({ email: 'OWNER@EXAMPLE.COM', password: 'password123' });
    expect(loginUpper.status).toBe(200);
  });

  it('answers 409 for duplicate email registration', async () => {
    await supertest(app)
      .post('/api/auth/register')
      .send({ name: 'One', email: 'dup@example.com', password: 'password123' });
    const second = await supertest(app)
      .post('/api/auth/register')
      .send({ name: 'Two', email: 'dup@example.com', password: 'password456' });
    expect(second.status).toBe(409);
    expect(second.body.error).toEqual(expect.any(String));
  });

  it('answers a generic 401 for wrong password and unknown email', async () => {
    await supertest(app)
      .post('/api/auth/register')
      .send({ name: 'One', email: 'login@example.com', password: 'password123' });

    const wrongPassword = await supertest(app)
      .post('/api/auth/login')
      .send({ email: 'login@example.com', password: 'wrongpassword' });
    expect(wrongPassword.status).toBe(401);
    expect(wrongPassword.body.error).toBe('Invalid email or password');

    const unknownEmail = await supertest(app)
      .post('/api/auth/login')
      .send({ email: 'ghost@example.com', password: 'whatever1' });
    expect(unknownEmail.status).toBe(401);
    expect(unknownEmail.body.error).toBe(wrongPassword.body.error);
  });

  it('requires a bearer token for /api/me (401) and returns the subscription summary (200)', async () => {
    const noToken = await supertest(app).get('/api/me');
    expect(noToken.status).toBe(401);
    expect(noToken.body.error).toEqual(expect.any(String));

    const badToken = await supertest(app).get('/api/me').set('Authorization', 'Bearer garbage');
    expect(badToken.status).toBe(401);

    const user = await registerUser(app);
    const me = await supertest(app).get('/api/me').set(authHeader(user.token));
    expect(me.status).toBe(200);
    expect(me.body).toMatchObject({ id: user.id, email: user.email });
    expect(me.body.subscription).toMatchObject({ plan: 'FREE', status: 'ACTIVE', effectiveStatus: 'ACTIVE' });
    expect(me.body.passwordHash).toBeUndefined();
  });

  it('answers 404 JSON for unknown /api routes', async () => {
    const res = await supertest(app).get('/api/does-not-exist');
    expect(res.status).toBe(404);
    expect(res.body.error).toEqual(expect.any(String));
  });

  it('reports health as ok', async () => {
    const res = await supertest(app).get('/api/health');
    expect(res.status).toBe(200);
    expect(res.body).toEqual({ status: 'ok' });
  });
});
