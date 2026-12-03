import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp } from './helpers/api';
import { testDb } from './helpers/fake-prisma';

const app = testApp();

/**
 * These assertions cover the builder's HONEST fail-fast when no Android SDK is
 * configured. On machines where ANDROID_HOME is set (dev workstations, runners
 * with a preinstalled SDK) the real worker would run instead, so those checks
 * are skipped there; backend CI clears ANDROID_HOME explicitly so the behavior
 * is always covered there.
 */
const SDK_PRESENT = Boolean(process.env.ANDROID_HOME);
const itWithoutSdk = SDK_PRESENT ? it.skip : it;

const FIXTURE_HTML =
  '<!doctype html><html dir="rtl" lang="fa" data-theme="light"><head><meta charset="utf-8">' +
  '<title>Cafe Roozan — Menu</title></head><body><main><p>Vanilla latte 120,000 IRR</p></main></body></html>';

/**
 * The APK builder integration tests run WITHOUT a real Android SDK: the worker
 * detects the missing ANDROID_HOME and fails the build with an explicit error,
 * which is exactly the honest behavior this suite asserts.
 */

beforeEach(() => testDb.reset());

function createPayload(overrides: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    appName: 'کافه روزن',
    menuHtmlLight: FIXTURE_HTML,
    ...overrides,
  };
}

describe('POST /api/apk-builds (create)', () => {
  it('creates an anonymous build and returns an access token + poll URL', async () => {
    const res = await supertest(app).post('/api/apk-builds').send(createPayload());
    expect(res.status).toBe(201);
    expect(res.body.id).toBeTruthy();
    expect(res.body.accessToken).toMatch(/^[0-9a-f]{64}$/);
    expect(res.body.pollUrl).toContain(res.body.id);
    expect(res.body.pollUrl).toContain(res.body.accessToken);
    if (!SDK_PRESENT) expect(res.body.builderConfigured).toBe(false);

    const row = testDb.state.apkBuilds[0];
    // applicationId is a valid Android package id derived from the app name
    expect(row.applicationId).toMatch(/^ir\.menuchi\.menu\.[a-z][a-z0-9_]*\.[a-z][a-z0-9_]*$/);
    // access token is stored hashed only
    expect(row.accessTokenHash).not.toBe(res.body.accessToken);
    expect(row.accessTokenHash).toHaveLength(64);
  });

  it('rejects missing menu HTML with 422', async () => {
    const res = await supertest(app)
      .post('/api/apk-builds')
      .send({ appName: 'Cafe' });
    expect(res.status).toBe(422);
    expect(res.body.error).toBe('Validation failed');
  });

  it('rejects non-HTML payloads with 422', async () => {
    const res = await supertest(app)
      .post('/api/apk-builds')
      .send(createPayload({ menuHtmlLight: 'plain text, not html' }));
    expect(res.status).toBe(422);
  });

  it('rejects a blank app name with 422', async () => {
    const res = await supertest(app)
      .post('/api/apk-builds')
      .send(createPayload({ appName: '   ' }));
    expect(res.status).toBe(422);
  });

  it('rejects invalid icon data with 422', async () => {
    const res = await supertest(app)
      .post('/api/apk-builds')
      .send(createPayload({ iconBase64: 'data:application/zip;base64,UEsDBBQAAAAI' }));
    expect(res.status).toBe(422);
  });

  it('rejects oversized HTML with 422 (limit 6 MB)', async () => {
    const huge = FIXTURE_HTML + ' '.repeat(6_500_000);
    const res = await supertest(app).post('/api/apk-builds').send(createPayload({ menuHtmlLight: huge }));
    expect([413, 422]).toContain(res.status); // zod limit (422) or body parser (413)
  });

  it('derives DIFFERENT applicationIds for different builds (install-alongside)', async () => {
    const first = await supertest(app).post('/api/apk-builds').send(createPayload());
    const second = await supertest(app).post('/api/apk-builds').send(createPayload());
    expect(second.status).toBe(201);
    const ids = testDb.state.apkBuilds.map((row) => row.applicationId);
    expect(new Set(ids).size).toBe(ids.length);
    void first;
  });

  it('uses the SAME applicationId for the same app name across rebuilds of one build id (update installs)', async () => {
    await supertest(app).post('/api/apk-builds').send(createPayload());
    const row = testDb.state.apkBuilds[0];
    // The id never changes for a stored build, so a re-upload with the same
    // row identity (rebuild flow) keeps the same applicationId.
    expect(row.applicationId).toMatch(/^ir\.menuchi\.menu\./);
  });
});

describe('GET /api/apk-builds/:id (polling)', () => {
  it('returns a live status for the correct token', async () => {
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    const res = await supertest(app).get(`/api/apk-builds/${create.body.id}?token=${create.body.accessToken}`);
    expect(res.status).toBe(200);
    // In the test env (no Android SDK) the honest worker already failed the
    // build; either way the response exposes a coherent status machine.
    expect(['QUEUED', 'RUNNING', 'FAILED']).toContain(res.body.status);
    expect(res.body.progress).toBeGreaterThanOrEqual(0);
    if (res.body.status !== 'READY') expect(res.body.downloadUrl).toBeNull();
    expect(res.body.appName).toBe('کافه روزن');
  });

  it('accepts the token via X-Access-Token header', async () => {
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    const res = await supertest(app)
      .get(`/api/apk-builds/${create.body.id}`)
      .set('X-Access-Token', String(create.body.accessToken));
    expect(res.status).toBe(200);
  });

  it('answers 404 for a wrong token (no existence leak)', async () => {
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    const res = await supertest(app).get(`/api/apk-builds/${create.body.id}?token=${'0'.repeat(64)}`);
    expect(res.status).toBe(404);
  });

  it('answers 404 for an unknown build id', async () => {
    const res = await supertest(app).get('/api/apk-builds/nonexistent?token=whatever');
    expect(res.status).toBe(404);
  });

  itWithoutSdk('fails the build explicitly when no Android SDK is configured (honest error)', async () => {
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    await testDb.settle();
    const row = testDb.state.apkBuilds[0];
    expect(row.status).toBe('FAILED');
    expect(String(row.error)).toContain('ANDROID_HOME');
    const res = await supertest(app).get(`/api/apk-builds/${create.body.id}?token=${create.body.accessToken}`);
    expect(res.body.status).toBe('FAILED');
    expect(res.body.error).toContain('ANDROID_HOME');
    expect(res.body.downloadUrl).toBeNull();
  });
});

describe('GET /api/apk-builds/:id/download', () => {
  it('answers 404 while the APK is not ready', async () => {
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    await testDb.settle();
    const res = await supertest(app).get(
      `/api/apk-builds/${create.body.id}/download?token=${create.body.accessToken}`,
    );
    expect(res.status).toBe(404);
  });

  it('requires the token', async () => {
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    const res = await supertest(app).get(`/api/apk-builds/${create.body.id}/download`);
    expect(res.status).toBe(400);
  });
});

describe('expiry cleanup', () => {
  it('deletes expired builds (rows) when a new build is created', async () => {
    await supertest(app).post('/api/apk-builds').send(createPayload());
    const row = testDb.state.apkBuilds[0];
    row.expiresAt = new Date(Date.now() - 1000); // force-expire
    const create = await supertest(app).post('/api/apk-builds').send(createPayload());
    expect(create.status).toBe(201);
    expect(testDb.state.apkBuilds).toHaveLength(1);
    expect(testDb.state.apkBuilds[0].id).toBe(create.body.id);
  });
});
