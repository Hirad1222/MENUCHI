# MENUCHI Payment Setup (PRO subscriptions)

MENUCHI's PRO tier is a **monthly subscription**. This document explains the
subscription lifecycle, the gateway adapter design, how to configure ZarinPal
for real payments, the sandbox mode for development, and the webhook +
verification pipeline. Endpoint-level detail (payloads, status codes) lives
in [API.md](API.md).

## The model

- **Plan**: `PRO_MONTHLY` — the only plan.
- **Price**: `SUBSCRIPTION_MONTHLY_PRICE_IRR` (integer, **Iranian rials**).
  This value is what checkout charges and stores on the payment record.
- **What PRO unlocks** (enforced server-side): online publishing
  (`POST /api/menus/:id/publish` returns `402` without an active
  subscription), custom domains, public menu hosting, QR of the public URL,
  analytics.

## Subscription lifecycle

| State | Meaning |
| --- | --- |
| `ACTIVE` | Paid-up; publishing and PRO endpoints work |
| `PAST_DUE` | Period ended, payment not received yet — **7-day grace period**; PRO features still work during grace |
| `EXPIRED` | Grace elapsed without payment — PRO features are revoked (publishing returns `402`) |
| `CANCELED` | Cancelled (at period end or immediately, depending on the cancel request) |

Transitions are computed **server-side** from the subscription's period end
and the payment records:

- A successful payment (gateway verify or signed webhook) starts/extends a
  monthly period and sets `ACTIVE`.
- When `currentPeriodEnd` passes without payment → `PAST_DUE` with
  `graceEndsAt = currentPeriodEnd + 7 days`.
- When `graceEndsAt` passes without payment → `EXPIRED`.
- Cancellation sets `CANCELED` (optionally at period end).

## Gateway adapter design

All gateways implement one interface so the checkout/verify/webhook pipeline
is gateway-agnostic:

```
PaymentGateway
├── checkout(payment)      -> redirect URL + gateway reference   (create session)
├── verify(paymentRef)     -> authoritative status + amount      (server-side confirm)
└── isConfigured()         -> whether required credentials exist
```

| Implementation | When active | Notes |
| --- | --- | --- |
| `ZarinpalGateway` | `ZARINPAL_MERCHANT_ID` set | Real ZarinPal v4 request/verify calls |
| `SandboxGateway` | `PAYMENTS_SANDBOX=true` **and** `gateway:"sandbox"` in checkout | Local test flow, includes a test page; the backend **refuses to boot in production** with `PAYMENTS_SANDBOX=true` |

If the selected gateway is not configured, `POST /api/subscription/checkout`
answers **`503 PAYMENT_GATEWAY_NOT_CONFIGURED`** — MENUCHI never fakes a
payment or activates a subscription on client claims.

## ZarinPal — real configuration

1. Get your merchant ID (a 36-character UUID) from the ZarinPal panel.
2. Set it in the backend environment:

   ```bash
   ZARINPAL_MERCHANT_ID="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
   ```

3. Leave `PAYMENTS_SANDBOX=false` (or unset) for production.

### Request / verify flow

1. Client: `POST /api/subscription/checkout {plan:"PRO_MONTHLY", gateway:"zarinpal"}`
   → the backend creates a `PENDING` payment and calls ZarinPal's **request**
   endpoint with the amount (rials), returning
   `{paymentId, amount, currency, redirectUrl, status:"PENDING"}`.
2. Client: open `redirectUrl` — the user pays on ZarinPal.
3. ZarinPal redirects back to your configured callback. The client then calls
   `POST /api/payments/:id/verify` (owner-authenticated); the backend performs
   the **server-side verify** call against ZarinPal with the gateway
   reference and confirms the **amount and status** before activating the
   subscription.
4. Alternatively (or additionally), your ZarinPal webhook/notification hits
   `POST /api/payments/webhook` — see below.

Amounts and statuses are **always** confirmed against ZarinPal server-side;
what the client claims is irrelevant to activation.

### Callback handling

Configure your ZarinPal panel callback to land on the app/web page that then
calls `POST /api/payments/:id/verify` (the backend keeps the payment in
`PENDING` until verification succeeds). Handle both outcomes explicitly:
`PAID` → subscription ACTIVE/extended; `FAILED` → payment marked `FAILED`,
subscription stays as-is.

## Sandbox mode (development)

- Enable with `PAYMENTS_SANDBOX=true`; checkout accepts `gateway:"sandbox"`.
- The backend serves a small **test page at `/payments/sandbox.html`** that
  simulates the gateway redirect: it lists pending sandbox payments and lets
  you mark one `PAID` or `FAILED`, exercising the exact same verification and
  subscription-activation code paths as the real gateway.
- **Sandbox refuses production**: when the backend would run with production
  settings, it refuses to boot while `PAYMENTS_SANDBOX=true` — the sandbox
  cannot be accidentally left on. Never ship with `PAYMENTS_SANDBOX=true`.

## Webhook integration

For gateways/operations that push events, the backend exposes:

```
POST /api/payments/webhook        (public, HMAC-signed)
Header: x-menuchi-signature: <hex HMAC-SHA256 of the raw body>
Body:   { "eventRef": "...", "paymentRef": "...", "status": "PAID" | "FAILED" }
```

Rules:

- The HMAC-SHA256 signature is computed over the **exact raw request body**
  with `PAYMENTS_WEBHOOK_SECRET`. Missing/invalid signature → rejected.
- `eventRef` identifies the event; delivery is **idempotent** because
  `WebhookEvents.eventRef` is unique — replaying the same event can never
  double-extend a subscription.
- `paymentRef` is the gateway reference created at checkout.

**Signing snippet (node:crypto):**

```js
import { createHmac } from 'node:crypto';

const SECRET = process.env.PAYMENTS_WEBHOOK_SECRET;
const body = JSON.stringify({
  eventRef: 'evt-2026-000123',
  paymentRef: 'A00000000000000000000000000000000000',
  status: 'PAID',
});

const signature = createHmac('sha256', SECRET).update(body).digest('hex');
console.log(signature); // -> x-menuchi-signature header value
```

**curl:**

```bash
BASE=http://localhost:4000
BODY='{"eventRef":"evt-2026-000123","paymentRef":"A00000000000000000000000000000000000","status":"PAID"}'
SECRET="your-payments-webhook-secret"

SIG=$(node -e "const {createHmac}=require('node:crypto');process.stdout.write(\
createHmac('sha256',process.argv[1]).update(process.argv[2]).digest('hex'))" "$SECRET" "$BODY")

curl -s -X POST "$BASE/api/payments/webhook" \
  -H "Content-Type: application/json" \
  -H "x-menuchi-signature: $SIG" \
  -d "$BODY"
```

## Payment verification endpoint

```
POST /api/payments/:id/verify    (Bearer, payment owner)
```

Asks the backend to **verify the payment with the gateway** (ZarinPal verify)
and update the payment + subscription accordingly. This is the definitive,
server-side confirmation path — use it after the gateway redirect even if a
webhook was also sent (both paths are idempotent).

`GET /api/payments` lists the caller's payments (amount, currency, gateway,
status, gateway reference, timestamps).

## Security rules

1. **Server-side verification only.** Subscription activation happens only
   after the gateway itself confirms the payment (verify call or signed
   webhook with matching amount). Client assertions never activate anything.
2. **No client trust.** The `redirectUrl`, amounts shown in-app and callback
   parameters are informational; the backend re-derives everything from its
   own payment records.
3. **Secrets never in the APK/SPA.** `ZARINPAL_MERCHANT_ID`,
   `PAYMENTS_WEBHOOK_SECRET` and any gateway keys live only in backend
   environment variables.
4. **Idempotency everywhere.** Webhook replays (same `eventRef`) and double
   verify calls converge to the same state.
5. **Honest failure.** Unconfigured gateway → `503`; failed verification →
   payment `FAILED`; nothing silently pretends to be paid.
