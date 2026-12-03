import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp } from './helpers/api';
import { testDb } from './helpers/fake-prisma';

const app = testApp();

beforeEach(() => testDb.reset());

/** superagent parses image/svg+xml into a Buffer; normalize to text. */
function svgText(res: supertest.Response): string {
  return res.text ?? String(res.body);
}

describe('qr codes', () => {
  it('renders an SVG for a valid payload with image/svg+xml content type', async () => {
    const res = await supertest(app).get('/api/qr').query({ data: 'https://menu.example.com/public/cafe' });
    expect(res.status).toBe(200);
    expect(res.headers['content-type']).toContain('image/svg+xml');
    expect(svgText(res)).toContain('<svg');
    expect(svgText(res)).toContain('</svg>');
  });

  it('honors the size parameter (larger rendered SVG)', async () => {
    const small = await supertest(app).get('/api/qr').query({ data: 'hello', size: 64 });
    const big = await supertest(app).get('/api/qr').query({ data: 'hello', size: 512 });
    expect(small.status).toBe(200);
    expect(big.status).toBe(200);
    expect(svgText(big).length).toBeGreaterThan(svgText(small).length);
  });

  it('answers 400 on missing, oversized or invalid input', async () => {
    const missing = await supertest(app).get('/api/qr');
    expect(missing.status).toBe(400);
    expect(missing.body.error).toEqual(expect.any(String));

    const tooLong = await supertest(app).get('/api/qr').query({ data: 'x'.repeat(513) });
    expect(tooLong.status).toBe(400);

    const badSize = await supertest(app).get('/api/qr').query({ data: 'hello', size: 99999 });
    expect(badSize.status).toBe(400);
  });
});
