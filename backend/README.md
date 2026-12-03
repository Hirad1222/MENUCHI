# MENUCHI Backend

Express 4 + TypeScript (strict) + Prisma 5 + PostgreSQL REST API for MENUCHI —
the offline-first digital-menu app and PRO publishing platform.

## What lives here

- `src/` — application code (`src/server.ts` is the entrypoint, `src/app.ts`
  wires middleware + routers in the contract order).
- `prisma/` — schema, initial migration and the superadmin seed script.
- `tests/` — vitest suite. All unit tests run **without a database**: the
  Prisma client is replaced by an in-memory fake (`tests/helpers/fake-prisma.ts`).
- `Dockerfile`, `docker-compose.yml` — container build and local dev stack.

## Requirements

- Node.js ≥ 20
- PostgreSQL 14+ (only needed to actually run the server; tests are DB-free)

## Setup

```bash
cd backend
npm install
cp .env.example .env        # then edit the values (see table below)
npx prisma generate         # generate the typed client
npx prisma migrate deploy   # apply migrations to your database
npm run build               # tsc -> dist/
npm start                   # node dist/server.js  (or: npm run dev)
```

Create the initial SUPERADMIN account (refuses to run without the two
environment variables):

```bash
npx prisma db seed          # uses ADMIN_EMAIL + ADMIN_INITIAL_PASSWORD from .env
```

Docker (local dev): `docker compose up -d --build`, then
`docker compose run --rm migrate` for migrations + seed.

Docker (production stack with the admin panel and the optional Caddy edge
proxy): see `../deploy/docker-compose.yml`.

## Environment variables

| Variable | Required | Meaning |
| --- | --- | --- |
| `DATABASE_URL` | yes | PostgreSQL connection string used by Prisma. |
| `PORT` | no (default `4000`) | HTTP port the API listens on. |
| `NODE_ENV` | no (`development`/`test`/`production`) | In production the server refuses default secrets and the payment sandbox. |
| `JWT_SECRET` | yes in production | HS256 signing secret (7-day tokens). Generate: `openssl rand -hex 32`. |
| `CORS_ORIGINS` | no | Comma-separated allowlist of browser origins (e.g. the admin panel). |
| `PUBLIC_BASE_URL` | yes in production | Public API base URL; builds absolute redirect URLs (Zarinpal callback, sandbox page). |
| `PUBLIC_MENU_BASE_DOMAIN` | no | Base domain published menus live under; also the CNAME target for custom domains. |
| `PAYMENTS_WEBHOOK_SECRET` | yes in production | Shared HMAC-SHA256 secret for `POST /api/payments/webhook` (header `x-menuchi-signature`). |
| `SUBSCRIPTION_MONTHLY_PRICE_IRR` | no (default `1490000`) | PRO_MONTHLY price in whole Iranian Rial. |
| `ZARINPAL_MERCHANT_ID` | no | Zarinpal merchant UUID. Empty ⇒ zarinpal checkout fails honestly with `503 PAYMENT_GATEWAY_NOT_CONFIGURED`. |
| `PAYMENTS_SANDBOX` | no (default `true` in dev) | Enables the in-memory sandbox gateway + `/payments/sandbox.html` harness. Boot is refused when `NODE_ENV=production` and this is `true`. |
| `ADMIN_EMAIL`, `ADMIN_INITIAL_PASSWORD` | seed only | Credentials for the one-shot SUPERADMIN seed. |

## Payments

Two interchangeable adapters implement `PaymentGateway`
(`src/modules/payments/gateway.ts`):

1. **zarinpal** — real HTTP calls to
   `https://payment.zarinpal.com/pg/v4/payment/{request,verify}.json`.
   Requires `ZARINPAL_MERCHANT_ID`. See `docs/PAYMENT_SETUP.md` in the
   repository root for merchant onboarding details.
2. **sandbox** — deterministic in-memory harness, only when
   `PAYMENTS_SANDBOX=true`. Checkout redirects to
   `${PUBLIC_BASE_URL}/payments/sandbox.html?...`, a clearly-labeled
   "SANDBOX — NOT A REAL GATEWAY" page whose Confirm/Cancel buttons drive the
   real verify endpoint.

Subscription activation happens **exclusively** through:

- `POST /api/payments/webhook` — public, raw-body, HMAC-SHA256 verified,
  idempotent via `WebhookEvent.eventRef`; or
- `POST /api/payments/:id/verify` — owner-initiated real gateway
  verification.

Both share the same transactional activation service
(`applyPaymentSuccess`): payment `PENDING→PAID`, subscription upsert
`ACTIVE` with `currentPeriodEnd = max(now, old end) + 30 days`, audit log.
There is no client "assert paid" endpoint.

## Custom domains

1. `POST /api/domains {menuId, hostname}` → `PENDING` domain + TXT challenge
   `_menuchi-verify.<hostname>` = `menuchi-verify=<token>`.
2. The owner publishes that TXT record on their DNS zone.
3. `POST /api/domains/:id/verify` performs a **real** TXT lookup (injectable
   resolver; `node:dns/promises` in production). Match ⇒ `VERIFIED` +
   `isActive` + audit log. No match ⇒ `200 {verified:false, ...}` — success is
   never faked.
4. `GET /api/domains/:id/status` additionally resolves the CNAME target and
   runs a real TLS probe (`node:tls`, port 443, 4s timeout) reporting
   `validUntil`/`issuer`.
5. Verified + active domains are served by host-based routing: a request to
   `GET /public/<anything>` whose `Host` matches the domain renders that
   domain's menu.

## Rate limits

- global: 300 requests / 15 min per IP
- auth endpoints: 20 attempts / 15 min per IP
- public analytics events: 60 / min per IP

## Tests

```bash
npm test
```

vitest + supertest against `buildApp()`. `src/lib/prisma` is mocked with an
in-memory fake (unique-constraint P2002 semantics included), and DNS/TLS
probes are injected as fakes — no database and no network access is needed.
The production code keeps the real `node:dns` / `node:tls` implementations.

## Project layout

```
src/
  app.ts                 Express app: middleware order + route mounting
  server.ts              listen + graceful SIGTERM/SIGINT shutdown
  config/env.ts          zod-validated environment
  lib/                   prisma, jwt, errors, slug, hostname, dns, tls,
                         period helpers, crypto, pagination, logger
  middleware/            auth, rbac, validate (zod), rate limit, errorHandler
  modules/
    auth/                register/login/me
    businesses/          owner-scoped CRUD
    menus/               menus, publish/unpublish (PRO-gated)
    categories/ products/
    domains/             domain verification (real DNS) + status (real TLS)
    subscriptions/       plan catalog + checkout
    payments/            gateway interface, zarinpal, sandbox, webhook
    analytics/           public ingestion + owner aggregation (date_trunc)
    public/              public JSON + server-rendered HTML menu (renderer.ts)
    admin/               stats/users/menus/payments/audit-logs (ADMIN+)
    qr/                  SVG QR generator
    audit/               fire-and-forget audit logging
tests/                   vitest suite (DB-free, helpers/fake-prisma.ts)
prisma/                  schema.prisma, migration, seed.ts
```

## Error & pagination contract

- Errors: `{ error: string, code?: string, details?: unknown }`.
  Validation failures (zod) answer `422`; ownership misses answer `404`
  (indistinguishable from nonexistent resources).
- Admin/owner list endpoints: `{ items: [...], total, page, limit }` with
  `page` (1-based) and `limit` (default 20) query parameters.
