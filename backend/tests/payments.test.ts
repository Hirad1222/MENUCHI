import { describe, it, expect, beforeEach, vi } from 'vitest';
import supertest from 'supertest';

vi.mock('../src/lib/prisma', async () => {
  const { testDb } = await import('./helpers/fake-prisma');
  return { prisma: testDb.prisma };
});

import { testApp, registerUser, authHeader, signWebhookBody } from './helpers/api';
import { testDb } from './helpers/fake-prisma';

const app = testApp();
const DAY_MS = 86_400_000;

interface CheckoutResponse {
  paymentId: string;
  amount: number;
  currency: string;
  redirectUrl: string;
  status: string;
}

async function checkoutSandbox(token: string): Promise<CheckoutResponse> {
  const res = await supertest(app)
    .post('/api/subscription/checkout')
    .set(authHeader(token))
    .send({ plan: 'PRO_MONTHLY', gateway: 'sandbox' });
  if (res.status !== 201) {
    throw new Error(`checkout failed: ${res.status} ${JSON.stringify(res.body)}`);
  }
  return res.body as CheckoutResponse;
}

async function sendWebhook(payload: Record<string, unknown>, signature: string) {
  const raw = JSON.stringify(payload);
  return supertest(app)
    .post('/api/payments/webhook')
    .set('Content-Type', 'application/json')
    .set('x-menuchi-signature', signature)
    .send(raw);
}

beforeEach(() => {
  testDb.reset();
});

describe('payments', () => {
  it('starts a sandbox checkout: 201, IRR amount, redirectUrl pointing at the sandbox page', async () => {
    const user = await registerUser(app);
    const checkout = await checkoutSandbox(user.token);

    expect(checkout.paymentId).toEqual(expect.any(String));
    expect(checkout.amount).toBe(1_490_000);
    expect(checkout.currency).toBe('IRR');
    expect(checkout.status).toBe('PENDING');
    expect(checkout.redirectUrl).toContain('/payments/sandbox.html');
    expect(checkout.redirectUrl).toContain(`paymentId=${checkout.paymentId}`);
    expect(checkout.redirectUrl).toContain('authority=');

    const row = testDb.state.payments.find((p) => p.id === checkout.paymentId);
    expect(row).toMatchObject({ userId: user.id, status: 'PENDING', gateway: 'sandbox' });
    expect(row?.authority).toEqual(expect.any(String));
  });

  it('fails honestly with 503 PAYMENT_GATEWAY_NOT_CONFIGURED for zarinpal without merchant id', async () => {
    const user = await registerUser(app);
    const res = await supertest(app)
      .post('/api/subscription/checkout')
      .set(authHeader(user.token))
      .send({ plan: 'PRO_MONTHLY', gateway: 'zarinpal' });
    expect(res.status).toBe(503);
    expect(res.body.code).toBe('PAYMENT_GATEWAY_NOT_CONFIGURED');
    expect(res.body.error).toContain('ZARINPAL_MERCHANT_ID');
    // No dangling PENDING payment rows were created.
    expect(testDb.state.payments).toHaveLength(0);
  });

  it('rejects webhook calls without/with a bad signature (401)', async () => {
    const payload = { eventRef: 'evt-bad', paymentRef: 'ref', status: 'PAID' };

    const noSignature = await supertest(app)
      .post('/api/payments/webhook')
      .set('Content-Type', 'application/json')
      .send(JSON.stringify(payload));
    expect(noSignature.status).toBe(401);

    const badSignature = await sendWebhook(payload, 'deadbeef');
    expect(badSignature.status).toBe(401);

    const wrongSecret = await sendWebhook(payload, signWebhookBody(JSON.stringify({ hacked: true })));
    expect(wrongSecret.status).toBe(401);
    expect(testDb.state.webhookEvents).toHaveLength(0);
  });

  it('activates the subscription ~+30d on a valid PAID webhook', async () => {
    const user = await registerUser(app);
    const checkout = await checkoutSandbox(user.token);
    const payment = testDb.state.payments.find((p) => p.id === checkout.paymentId)!;

    const before = Date.now();
    const res = await sendWebhook(
      { eventRef: 'evt-paid-1', paymentRef: payment.gatewayRef as string, status: 'PAID' },
      signWebhookBody(
        JSON.stringify({ eventRef: 'evt-paid-1', paymentRef: payment.gatewayRef, status: 'PAID' }),
      ),
    );
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ ok: true, processed: true, duplicate: false });
    expect(res.body.subscription.status).toBe('ACTIVE');

    const sub = testDb.state.subscriptions.find((s) => s.userId === user.id)!;
    expect(sub.plan).toBe('PRO_MONTHLY');
    expect(sub.status).toBe('ACTIVE');
    const end = (sub.currentPeriodEnd as Date).getTime();
    expect(end - before).toBeGreaterThan(29 * DAY_MS);
    expect(end - before).toBeLessThan(31 * DAY_MS);

    const updatedPayment = testDb.state.payments.find((p) => p.id === checkout.paymentId)!;
    expect(updatedPayment.status).toBe('PAID');
    expect(updatedPayment.verifiedAt).toBeInstanceOf(Date);
    expect(updatedPayment.subscriptionId).toBe(sub.id);
  });

  it('is idempotent: a replayed webhook answers {duplicate:true} without extending again', async () => {
    const user = await registerUser(app);
    const checkout = await checkoutSandbox(user.token);
    const payment = testDb.state.payments.find((p) => p.id === checkout.paymentId)!;
    const payload = { eventRef: 'evt-replay', paymentRef: payment.gatewayRef, status: 'PAID' };

    const first = await sendWebhook(payload, signWebhookBody(JSON.stringify(payload)));
    expect(first.status).toBe(200);
    const endAfterFirst = (testDb.state.subscriptions.find((s) => s.userId === user.id)!.currentPeriodEnd as Date).getTime();

    const replay = await sendWebhook(payload, signWebhookBody(JSON.stringify(payload)));
    expect(replay.status).toBe(200);
    expect(replay.body).toEqual({ ok: true, duplicate: true });

    const endAfterReplay = (testDb.state.subscriptions.find((s) => s.userId === user.id)!.currentPeriodEnd as Date).getTime();
    expect(endAfterReplay).toBe(endAfterFirst);
    expect(testDb.state.webhookEvents).toHaveLength(1);
  });

  it('marks the payment FAILED on a FAILED webhook without touching the subscription', async () => {
    const user = await registerUser(app);
    const checkout = await checkoutSandbox(user.token);
    const payment = testDb.state.payments.find((p) => p.id === checkout.paymentId)!;
    const payload = { eventRef: 'evt-fail', paymentRef: payment.gatewayRef, status: 'FAILED' };

    const res = await sendWebhook(payload, signWebhookBody(JSON.stringify(payload)));
    expect(res.status).toBe(200);
    expect(res.body).toMatchObject({ ok: true, processed: true, status: 'FAILED' });

    const updatedPayment = testDb.state.payments.find((p) => p.id === checkout.paymentId)!;
    expect(updatedPayment.status).toBe('FAILED');

    const sub = testDb.state.subscriptions.find((s) => s.userId === user.id)!;
    expect(sub.plan).toBe('FREE');
  });

  it('answers a webhook for an unknown paymentRef without side effects', async () => {
    const payload = { eventRef: 'evt-unknown', paymentRef: 'no-such-ref', status: 'PAID' };
    const res = await sendWebhook(payload, signWebhookBody(JSON.stringify(payload)));
    expect(res.status).toBe(200);
    expect(res.body.processed).toBe(false);
    expect(testDb.state.subscriptions).toHaveLength(0);
  });

  it('activates via POST /api/payments/:id/verify after the sandbox session was confirmed', async () => {
    const user = await registerUser(app);
    const checkout = await checkoutSandbox(user.token);
    const payment = testDb.state.payments.find((p) => p.id === checkout.paymentId)!;

    // Verify before confirming the sandbox session: honest failure.
    const early = await supertest(app).post(`/api/payments/${checkout.paymentId}/verify`).set(authHeader(user.token)).send();
    expect(early.status).toBe(200);
    expect(early.body.verified).toBe(false);
    expect(testDb.state.payments.find((p) => p.id === checkout.paymentId)!.status).toBe('FAILED');

    // Start a fresh payment, confirm it on the sandbox page, then verify.
    const checkout2 = await checkoutSandbox(user.token);
    const payment2 = testDb.state.payments.find((p) => p.id === checkout2.paymentId)!;
    const confirm = await supertest(app)
      .post('/api/payments/sandbox/confirm')
      .send({ authority: payment2.authority });
    expect(confirm.status).toBe(200);

    const before = Date.now();
    const verify = await supertest(app)
      .post(`/api/payments/${checkout2.paymentId}/verify`)
      .set(authHeader(user.token))
      .send();
    expect(verify.status).toBe(200);
    expect(verify.body).toMatchObject({ verified: true, status: 'PAID' });
    expect(verify.body.refId).toEqual(expect.any(String));
    expect(verify.body.subscription.status).toBe('ACTIVE');

    const end = (testDb.state.subscriptions.find((s) => s.userId === user.id)!.currentPeriodEnd as Date).getTime();
    expect(end - before).toBeGreaterThan(29 * DAY_MS);
    expect(end - before).toBeLessThan(31 * DAY_MS);
  });

  it('keeps verify endpoint ownership strict (other user -> 404)', async () => {
    const owner = await registerUser(app);
    const other = await registerUser(app);
    const checkout = await checkoutSandbox(owner.token);

    const res = await supertest(app)
      .post(`/api/payments/${checkout.paymentId}/verify`)
      .set(authHeader(other.token))
      .send();
    expect(res.status).toBe(404);
  });

  it('returns the user\'s own payment history only', async () => {
    const owner = await registerUser(app);
    const other = await registerUser(app);
    await checkoutSandbox(owner.token);
    await checkoutSandbox(other.token);

    const res = await supertest(app).get('/api/payments').set(authHeader(owner.token));
    expect(res.status).toBe(200);
    expect(res.body.data).toHaveLength(1);
    expect(res.body.data[0].gateway).toBe('sandbox');
    expect(res.body.data[0].userId).toBeUndefined(); // projection does not leak other fields
    expect(res.body.data[0].status).toBe('PENDING');
  });

  it('refuses the sandbox endpoints and page when the sandbox is disabled is enforced at boot (env)', async () => {
    // Documented behavior: config/env throws when NODE_ENV=production and PAYMENTS_SANDBOX=true.
    // Here we only assert the sandbox page requires paymentId+authority.
    const res = await supertest(app).get('/payments/sandbox.html');
    expect(res.status).toBe(400);
    expect(res.body.error).toEqual(expect.any(String));
  });

  it('serves the sandbox harness page for a valid paymentId+authority with the warning banner', async () => {
    const user = await registerUser(app);
    const checkout = await checkoutSandbox(user.token);

    const res = await supertest(app).get('/payments/sandbox.html').query({
      paymentId: checkout.paymentId,
      authority: testDb.state.payments.find((p) => p.id === checkout.paymentId)!.authority as string,
    });
    expect(res.status).toBe(200);
    expect(res.text).toContain('SANDBOX');
    expect(res.text).toContain('NOT A REAL GATEWAY');
    expect(res.text).toContain(checkout.paymentId);
  });
});
