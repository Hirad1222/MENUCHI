# MENUCHI Architecture

This document describes how MENUCHI is built: the Android client layering,
the backend request pipeline, the data model, the provider-adapter design and
the security model. Endpoint-level detail lives in [API.md](API.md); operator
guides live in [DOMAIN_SETUP.md](DOMAIN_SETUP.md),
[PAYMENT_SETUP.md](PAYMENT_SETUP.md) and [DEPLOYMENT.md](DEPLOYMENT.md).

```
 ┌────────────────────────────┐         ┌──────────────────────────────┐
 │     Android app (Kotlin)   │         │    Admin panel (React SPA)   │
 │  offline-first menu builder│         │  operator console over       │
 │  PRO: publish/domains/etc. │         │  /api/admin/* (JWT)          │
 └─────────────┬──────────────┘         └───────────────┬──────────────┘
               │ REST + JWT                             │ REST + JWT
               ▼                                        ▼
 ┌──────────────────────────────────────────────────────────────────────┐
 │        Backend (Node.js + TypeScript, Express, Prisma, port 4000)      │
 │  auth · businesses · menus · categories · products · domains ·        │
 │  subscriptions · payments · analytics · public · qr · admin           │
 └───────┬────────────────────┬───────────────────────┬─────────────────┘
         │                    │                       │
 ┌───────▼───────┐   ┌────────▼────────┐    ┌─────────▼──────────┐
 │  PostgreSQL   │   │  DNS adapters   │    │  TLS probe +       │
 │  (Prisma)     │   │  TXT/CNAME/A    │    │  Caddy/certbot     │
 └───────────────┘   └─────────────────┘    └────────────────────┘
```

## Android client — Clean Architecture

The Android project is a multi-module Gradle build. Dependencies point
inwards only: framework code depends on domain code, never the reverse.

| Module | Responsibility | Rules |
| --- | --- | --- |
| `:core:domain` | Pure models and repository interfaces (Menu, Category, Product, Business, Domain, Subscription, analytics), use cases | No Android/framework imports; 100 % unit-testable |
| `:core:database` | Room implementation of the persistence interfaces: entities, DAOs, type converters, the backup/restore reader | Only `:core:domain` + Room |
| `:core:common` | Utilities and engines shared by everything: Persian digits, price formatting, the HTML menu renderer used for export/preview, JSON backup engine | Pure Kotlin/JVM |
| `:core:designsystem` | Brand theme (green `#0E7C4A`), typography, dark/light color schemes, shared Compose components | Compose-only, no business logic |
| `:app` | Screens, ViewModels (MVVM), navigation, the offline/PRO split, DI | Composes the modules |

### Offline-first data flow

- Room (`:core:database`) is the **single source of truth** for menus,
  categories, products, images and backups. Every screen reads from a
  repository interface resolved to the Room implementation — the FREE edition
  never touches the network.
- PRO features (publish, domains, analytics, subscription) go through the
  same repository interfaces, backed by the Retrofit network layer. When the
  backend is unreachable the UI shows explicit error states; nothing is
  simulated.
- Publishing is gated by the server: `POST /api/menus/:id/publish` answers
  `402` without an active PRO subscription, and the app routes to the
  subscription screen.

### Manual dependency injection

There is no reflection-based DI framework. `:app` builds an `AppContainer`
at startup (Application scope): it constructs the Room database, the
network/API clients, the repositories and the settings store, and hands
them to ViewModels through factories. Benefits: fast builds, no annotation
processors, trivially testable — the unit tests inject fakes for every
repository interface.

### RTL and localization

- The app ships English (`values/`) and Persian (`values-fa/`) strings.
- Per-app locales are used so the app language can differ from the system
  language (AndroidX per-app language preferences), which also drives RTL
  layout mirroring automatically.
- Persian digit rendering and IRR price formatting live in `:core:common`
  (`PersianDigits`, `PriceFormatter`) so exports (HTML/PDF), the preview and
  the UI always agree.

## Backend — request pipeline

The backend is Express + TypeScript. Every request passes through the
middleware chain in this order:

1. **Security headers** (helmet) — strict transport and content-type
   protections.
2. **CORS** — allow-list built from `CORS_ORIGINS` so the admin panel and
   web clients can call the API from browsers.
3. **Rate limiting** — global limits with stricter buckets on auth and
   payment endpoints to blunt credential stuffing and webhook abuse.
4. **Body parsing** — JSON bodies; the raw body is what HMAC webhook
   signatures are computed against.
5. **Request logging** — request id, method, path, status, duration.
6. **Authentication middleware** — verifies the `Authorization: Bearer <jwt>`
   header and attaches the user; public routes (health, public menu, QR,
   payment webhook) skip this.
7. **RBAC middleware** — `/api/admin/*` routes require role `ADMIN`;
   mutating admin routes (role changes) additionally require `SUPERADMIN`.
8. **Schema validation** — Zod schemas per route; failures produce `422`
   with field details.
9. **Route handler** — business logic via services; all data access is
   ownership-scoped to the authenticated user.
10. **Serialization** — consistent JSON shapes (entity ids, ISO timestamps).
11. **Central error handler** — everything funnels into the contract error
    envelope: `{ "error": string, "code"?: string, "details"?: any }` with
    `401/402/404/409/422/500` statuses. Unhandled exceptions never leak stack
    traces to clients.

## Data model

PostgreSQL via Prisma. The tables and their roles:

| Table | Purpose |
| --- | --- |
| `Users` | Accounts: name, email (unique), password hash, role (`USER`/`ADMIN`/`SUPERADMIN`) |
| `Businesses` | Top-level tenant owned by a user; profile fields (name, logo, description, phone, address, social links) |
| `Menus` | Belong to a business; title, slug (unique, used by `/public/:slug`), language, theme JSON, published flag |
| `Categories` | Belong to a menu; name, description, sort order |
| `Products` | Belong to a menu + category; name, description, integer price (whole currency units), image, availability, sort order |
| `Domains` | Custom hostnames for menus; hostname (unique platform-wide), verification token, ownership/DNS/TLS status |
| `DomainVerificationChallenges` | The TXT challenge per domain: name `_menuchi-verify.<hostname>`, value `menuchi-verify=<token>`, attempts, last check |
| `Subscriptions` | `PRO_MONTHLY` subscriptions per user; status `ACTIVE`/`PAST_DUE`/`EXPIRED`/`CANCELED`, current period end, cancel-at-period-end |
| `Payments` | Gateway payments: provider, gateway reference (unique), integer amount, currency, status `PENDING`/`PAID`/`FAILED` |
| `WebhookEvents` | Raw webhook events keyed by `eventRef` (**unique**) — the idempotency ledger: replaying an event is a no-op |
| `MenuAnalyticsEvents` | Public menu events (`VIEW`/`PRODUCT_VIEW`/`CLICK`) bucketed per day for aggregation |
| `AuditLogs` | Privileged mutations: actor, action, entity type/id, IP, metadata |

Relations follow the natural ownership chain
`User → Business → Menu → Category/Product`, with `Domain` and
`Subscription`/`Payment` tied back to their owners; deleting a menu cascades
to its categories, products, domains and analytics so no orphaned hostnames
or events survive.

## Provider adapters — the honesty boundary

External systems are reached through small interfaces so the core logic stays
testable and operators know exactly what must be configured:

| Interface | Production implementation | Test/dev implementation |
| --- | --- | --- |
| `PaymentGateway` | `ZarinpalGateway` — real ZarinPal v4 request/verify calls with `ZARINPAL_MERCHANT_ID` | `SandboxGateway` — local test flow, active only with `PAYMENTS_SANDBOX=true`; the backend refuses to boot in production with sandbox enabled |
| `TxtResolver` / `CnameResolver` | Real DNS lookups (`node:dns` `resolveTxt`/`resolveCname`) against live DNS | Injected fake resolvers in unit tests |
| TLS status check | Real TLS probe of the hostname reporting `reachable`, `validUntil`, `issuer` | Injected probe in unit tests |

**What is real, what needs an operator:**

- Real (works out of the box): JWT auth, RBAC, publishing gate, DNS TXT
  verification lookups, TLS state probing, HMAC webhook validation,
  idempotency ledger, QR SVG rendering, analytics aggregation, audit log.
- Needs operator credentials/infrastructure: `ZARINPAL_MERCHANT_ID` (a real
  ZarinPal merchant account), the `PUBLIC_MENU_BASE_DOMAIN` DNS zone plus
  wildcard records, and certificate issuance (Caddy on-demand TLS or
  certbot — see [DOMAIN_SETUP.md](DOMAIN_SETUP.md)).
- Never faked: if a gateway is not configured, checkout returns `503`; if
  DNS is not propagated, verification fails honestly; if TLS is not yet
  issued, the probe reports it. There is no simulation mode that pretends
  success.

## Security model

- **Authentication**: bcrypt password hashes; JWT bearer tokens; `/api/me`
  resolves the caller. Tokens expire; expired tokens yield `401` and clients
  clear their session.
- **RBAC**: three roles. `/api/admin/*` requires `ADMIN`;
  `PATCH /api/admin/users/:id/role` requires `SUPERADMIN`. Admins cannot
  escalate themselves; every admin mutation writes an `AuditLogs` row
  (actor, action, entity, IP).
- **Ownership scoping**: every businesses/menus/categories/products/domains/
  payments query filters by the authenticated owner. Foreign ids answer
  `404`, never leak data.
- **Payments**: server-side verification only (`POST
  /api/payments/:id/verify` calls the gateway); webhooks are HMAC-SHA256
  signed (`x-menuchi-signature`) and idempotent through the unique
  `WebhookEvents.eventRef`; subscription state transitions
  (`ACTIVE → PAST_DUE → EXPIRED`, 7-day grace) are computed server-side.
- **Domains**: ownership is proven via a DNS TXT challenge before a hostname
  can route to a menu; hostnames are unique (duplicate binding returns
  `409`); disconnecting a domain clears its routing and requires
  re-verification to reactivate (anti-hijack).
- **Rate limits**: global per-IP limits plus stricter buckets on
  `/api/auth/*` and payment endpoints.
