# MENUCHI API Reference

Complete reference for the MENUCHI backend REST API. The backend listens on
port **4000** by default; every path below is relative to its base URL, e.g.
`http://localhost:4000`.

The Android PRO client, the admin panel and this document are generated from
the same contract — if an endpoint changes, all three change together.

## Conventions

- **Content type**: request and response bodies are JSON, except the QR
  endpoint (SVG) and the server-rendered public menu (HTML).
- **Authentication**: JWT access tokens are sent as
  `Authorization: Bearer <token>`. Tokens are returned by
  `POST /api/auth/register` and `POST /api/auth/login`.
- **Roles**: `USER` (default), `ADMIN`, `SUPERADMIN`. Endpoints under
  `/api/admin/*` require `ADMIN` or `SUPERADMIN`.
- **Ownership**: businesses, menus, categories, products, domains and
  payments are scoped to the authenticated owner. Requests for another
  user's resources return `404`, not the resource.
- **Pagination**: list endpoints accept `page` (1-based) and `limit`
  (default `20`) as query parameters and return a total count so clients can
  page through results.
- **Errors**: every error response has the shape

  ```json
  { "error": "Human-readable message", "code": "MACHINE_READABLE_CODE", "details": {} }
  ```

  `error` is always present; `code` and `details` are optional.

| Status | Meaning | Typical cause |
| --- | --- | --- |
| 401 | Unauthorized | Missing/invalid/expired Bearer token |
| 402 | Payment required | `POST /api/menus/:id/publish` without an active PRO subscription |
| 404 | Not found | Unknown id, or a resource you do not own |
| 409 | Conflict | Registering a domain hostname that already exists |
| 422 | Unprocessable entity | Validation failure (e.g. password shorter than 8 characters) |

---

## Health

### `GET /api/health`

Public. Liveness check for load balancers and monitoring.

```json
{ "status": "ok" }
```

---

## Auth

### `POST /api/auth/register`

Public. Creates an account and returns a token immediately.

Request:

```json
{ "name": "Sara Ahmadi", "email": "sara@example.com", "password": "at-least-8-chars" }
```

Validation: `password` must be at least 8 characters; `email` must be unique.

Response **201**:

```json
{
  "token": "eyJhbGciOi...",
  "user": { "id": "cuid", "name": "Sara Ahmadi", "email": "sara@example.com", "role": "USER" }
}
```

Errors: `422` validation (short password, bad email), `409` when the email is
already registered.

### `POST /api/auth/login`

Public.

Request: `{ "email": "sara@example.com", "password": "..." }`

Response **200**: same shape as register (`{ "token", "user" }`).

Errors: `401` wrong credentials, `422` validation.

### `GET /api/me`

Bearer required. Returns the authenticated user (including `role`, which the
admin panel uses to decide whether the SUPERADMIN-only role editor is shown).

Response **200**:

```json
{ "user": { "id": "cuid", "name": "Sara Ahmadi", "email": "sara@example.com", "role": "USER" } }
```

Errors: `401` missing/invalid token.

---

## Businesses

A business is the top-level container owned by a user; menus belong to
businesses. All endpoints require a Bearer token.

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/businesses` | Create a business for the caller |
| `GET` | `/api/businesses` | List the caller's businesses (paginated) |
| `GET` | `/api/businesses/:id` | Fetch one owned business |
| `PUT` | `/api/businesses/:id` | Update an owned business |

Example — create:

```bash
curl -X POST "$BASE/api/businesses" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"name":"Cafe Bahar","description":"Specialty coffee","currency":"IRR"}'
```

Responses return the business object (`201` on create) including its `id`.
`404` is returned when the id does not exist or is not owned by the caller.

---

## Menus

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/menus` | Create a menu (belongs to one of your businesses) |
| `GET` | `/api/menus` | List your menus (paginated) |
| `GET` | `/api/menus/:id` | Fetch an owned menu (with categories/products) |
| `PUT` | `/api/menus/:id` | Update name/theme/content of an owned menu |
| `DELETE` | `/api/menus/:id` | Delete an owned menu (cascades) |
| `POST` | `/api/menus/:id/publish` | Publish: make the menu live on the public site |
| `POST` | `/api/menus/:id/unpublish` | Take a published menu offline |

### Publishing gate (PRO)

`POST /api/menus/:id/publish` requires an **active PRO subscription**. When
the caller has no active subscription the backend responds:

```json
HTTP/1.1 402 Payment Required
{ "error": "An active PRO subscription is required to publish menus.", "code": "PRO_REQUIRED" }
```

Start a subscription via `POST /api/subscription/checkout` (below). The gate
is enforced server-side and cannot be bypassed by the client.

---

## Categories

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/menus/:menuId/categories` | Create a category inside an owned menu |
| `PUT` | `/api/categories/:id` | Update an owned category |
| `DELETE` | `/api/categories/:id` | Delete an owned category |

Responses return the category object; `404` when the menu/category is not
owned by the caller.

---

## Products

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/menus/:menuId/products` | Create a product inside an owned menu |
| `PUT` | `/api/products/:id` | Update an owned product |
| `DELETE` | `/api/products/:id` | Delete an owned product |

Prices are integers in whole currency units (IRR) — never fractional.
Responses return the product object; `404` when not owned by the caller.

---

## Domains (PRO)

Custom hostnames for published menus. The full operational flow, DNS records
and TLS guidance live in [DOMAIN_SETUP.md](DOMAIN_SETUP.md).

### `POST /api/domains`

Bearer required. Attach a hostname to an owned menu.

Request: `{ "menuId": "cuid", "hostname": "menu.customer-cafe.com" }`

Response **201**: the created domain record, including the verification token
needed for the TXT record.

Errors: `409` when the hostname is already registered (hostnames are unique
across the platform — duplicate binding is prevented by design), `404` when
the menu is not owned by the caller, `422` validation.

### `POST /api/domains/:id/verify`

Bearer required (owner). Performs a **real DNS lookup** of the TXT record:

- Name: `_menuchi-verify.<hostname>`
- Expected value: `menuchi-verify=<token>`

The check runs against live DNS (`node:dns` TXT resolution) — there is no
simulation mode. Until the operator publishes the TXT record and DNS
propagates, verification fails with an explicit error.

Response **200** with the verification result and updated domain state.

### `GET /api/domains/:id/status`

Bearer required (owner). Full status snapshot used by the app's domain
screen:

```json
{
  "status": "VERIFIED",
  "dns": {
    "txtName": "_menuchi-verify.menu.customer-cafe.com",
    "txtFound": true,
    "cnameExpected": "menus.example.com",
    "cnameFound": true
  },
  "tls": {
    "reachable": true,
    "validUntil": "2026-06-01T00:00:00.000Z",
    "issuer": "Let's Encrypt"
  },
  "active": true
}
```

- `dns.txtFound` — the verification TXT record currently resolves.
- `cnameExpected` — target for subdomains (apex domains use `A`/`ALIAS`
  records instead; see DOMAIN_SETUP.md).
- `tls` — reported by a **real TLS probe** of the hostname. Certificate
  issuance itself is performed by your reverse proxy (Caddy or certbot);
  the backend only reports the observed certificate state.
- `active` — routing for this hostname is live.

### `DELETE /api/domains/:id`

Bearer required (owner). Removes the domain binding. Re-adding the same
hostname later requires re-verification (anti-hijack: a stale binding can
never be silently re-activated).

---

## Subscription

### `GET /api/subscription`

Bearer required. Returns the caller's subscription state
(`ACTIVE`, `PAST_DUE`, `EXPIRED`, `CANCELED`) with the current period end.
Lifecycle rules are documented in [PAYMENT_SETUP.md](PAYMENT_SETUP.md):
`PAST_DUE` grants a 7-day grace period before the subscription expires.

### `POST /api/subscription/checkout`

Bearer required. Starts a PRO subscription checkout.

Request:

```json
{ "plan": "PRO_MONTHLY", "gateway": "zarinpal" }
```

- `plan`: `"PRO_MONTHLY"` (the only plan).
- `gateway`: `"zarinpal"` (requires a configured `ZARINPAL_MERCHANT_ID`) or
  `"sandbox"` (development only, `PAYMENTS_SANDBOX=true`).

Response **201**:

```json
{
  "paymentId": "cuid",
  "amount": 490000,
  "currency": "IRR",
  "redirectUrl": "https://www.zarinpal.com/pg/StartPay/A00000000000000000000000000000000000",
  "status": "PENDING"
}
```

The price comes from the `SUBSCRIPTION_MONTHLY_PRICE_IRR` environment
variable. Errors: `422` (unknown plan/gateway), `503
PAYMENT_GATEWAY_NOT_CONFIGURED` when the selected gateway is not configured —
checkout **never** fakes success.

---

## Payments

### `POST /api/payments/webhook`

**Public** (gateway → backend). Secured by an HMAC-SHA256 signature in the
`x-menuchi-signature` header, computed over the exact request body with the
`PAYMENTS_WEBHOOK_SECRET`.

Body:

```json
{ "eventRef": "evt-2026-000123", "paymentRef": "A00000000000000000000000000000000000", "status": "PAID" }
```

- `eventRef` — unique id of this webhook event; delivery is **idempotent**
  via the `WebhookEvent(eventRef)` unique constraint. Replaying the same
  event has no additional effect.
- `paymentRef` — the gateway's reference for the payment started by
  checkout.
- `status` — `"PAID"` or `"FAILED"`.

**Signing example (node:crypto)** — the signature is computed over the exact
raw body bytes that are sent:

```js
import { createHmac } from 'node:crypto';

const SECRET = process.env.PAYMENTS_WEBHOOK_SECRET; // shared with the backend
const body = JSON.stringify({
  eventRef: 'evt-2026-000123',
  paymentRef: 'A00000000000000000000000000000000000',
  status: 'PAID',
});

const signature = createHmac('sha256', SECRET).update(body).digest('hex');
console.log('x-menuchi-signature:', signature);
```

Requests with a missing/invalid signature are rejected; see
[PAYMENT_SETUP.md](PAYMENT_SETUP.md) for the gateway-side integration and a
ready-to-use `curl`.

### `POST /api/payments/:id/verify`

Bearer required (payment owner). Asks the gateway to verify the payment
server-side (ZarinPal verify call) and updates the payment + subscription
accordingly. The client can also use it after the gateway redirect. Amounts
and status are always confirmed against the gateway — client assertions are
never trusted.

### `GET /api/payments`

Bearer required. The caller's payment history (paginated), newest first:
amount, currency, gateway, status, gateway reference, timestamps.

---

## Analytics

### `POST /api/public/:slug/events`

Public. Fired by the public menu page/QR landing for a published menu.

```json
{ "type": "PRODUCT_VIEW", "productId": "cuid", "sessionId": "f0e1d2c3..." }
```

- `type`: `"VIEW"` | `"PRODUCT_VIEW"` | `"CLICK"`
- `productId`: required for product-scoped events
- `sessionId`: anonymous visitor session id (client-generated, not a user id)

Response **202/204**-style acknowledgement. Only published menus accept
events.

### `GET /api/analytics/:menuId?days=30`

Bearer required (menu owner). Aggregates for the last `days` days (default
30):

```json
{
  "totals": { "view": 1520, "productView": 4310, "click": 620 },
  "byDay": [ { "day": "2026-01-01", "view": 60, "productView": 180, "click": 25 } ],
  "topProducts": [ { "productId": "cuid", "name": "Espresso", "views": 340, "clicks": 88 } ]
}
```

---

## Public menu

### `GET /api/public/:slug`

Public JSON representation of a published menu (categories, products, theme)
for API consumers and the Android preview. `404` for unknown or unpublished
slugs.

### `GET /public/:slug`

Server-rendered HTML menu — what visitors and QR codes open. When a custom
domain is active, the backend routes by `Host` header, so the same content is
served on the operator's own hostname without the `/public/:slug` path.

---

## QR

### `GET /api/qr?data=...&size=...`

Public. Renders `data` as a QR code.

- `data` — URL-encoded string (typically the public menu URL)
- `size` — optional pixel size for the SVG viewport

Response: `image/svg+xml`.

```bash
curl -o menu-qr.svg "$BASE/api/qr?data=https%3A%2F%2Fmenus.example.com%2Fm%2Fcafe-bahar&size=512"
```

---

## Admin (role ADMIN/SUPERADMIN)

Every endpoint below requires `Authorization: Bearer <token>` of a user whose
role is `ADMIN` or `SUPERADMIN`; all privileged mutations are recorded in the
audit log.

List endpoints accept `page` (1-based) and `limit` (default 20).

### `GET /api/admin/stats`

Platform counters:

```json
{
  "users": 128,
  "menus": 310,
  "publishedMenus": 87,
  "domainsVerified": 19,
  "paymentsPaidTotalIrr": 24510000,
  "subscriptionsActive": 42
}
```

### `GET /api/admin/users?page=1&limit=20`

Paginated user directory (id, name, email, role, createdAt).

### `PATCH /api/admin/users/:id/role`

**SUPERADMIN only.** Changes a user's role.

Request: `{ "role": "ADMIN" }` — `role` is one of `USER`, `ADMIN`,
`SUPERADMIN`.

Plain admins receive `403`; the audit log records the change.

### `GET /api/admin/menus?page=1&limit=20`

All menus on the instance: name, owner, published state, category/product
counts, created date. Each menu row may include a `domains` array (the
Menu → domains relation); the admin panel's Domains page renders this field
when present and shows an explicit empty state otherwise.

### `GET /api/admin/payments?page=1&limit=20`

Payment ledger: amount, currency, gateway, status (`PENDING`/`PAID`/`FAILED`),
gateway reference, created/paid timestamps.

### `GET /api/admin/audit-logs?page=1&limit=20`

Audit trail, newest first: action, entityType, entityId, actor, IP,
timestamp.

---

## Quick curl tour

```bash
BASE=http://localhost:4000

# 1) Register
curl -s -X POST "$BASE/api/auth/register" \
  -H "Content-Type: application/json" \
  -d '{"name":"Sara","email":"sara@example.com","password":"s3cure-pass"}'
# -> 201 { "token": "...", "user": { ... } }

# 2) Login (same shape)
curl -s -X POST "$BASE/api/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"email":"sara@example.com","password":"s3cure-pass"}'
# -> 200 { "token": "...", "user": { ... } }
TOKEN="paste-token-here"

# 3) Start a PRO checkout (ZarinPal)
curl -s -X POST "$BASE/api/subscription/checkout" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"plan":"PRO_MONTHLY","gateway":"zarinpal"}'
# -> 201 { "paymentId": "...", "amount": 490000, "currency": "IRR",
#          "redirectUrl": "https://www.zarinpal.com/pg/StartPay/...", "status": "PENDING" }

# 4) Verify the payment after the gateway redirect (server-side gateway verify)
curl -s -X POST "$BASE/api/payments/$PAYMENT_ID/verify" \
  -H "Authorization: Bearer $TOKEN"

# 5) Simulate the gateway webhook (HMAC-SHA256 signature over the exact body)
BODY='{"eventRef":"evt-2026-000123","paymentRef":"A00000000000000000000000000000000000","status":"PAID"}'
SIG=$(node -e "const {createHmac}=require('node:crypto');\
process.stdout.write(createHmac('sha256', process.env.SECRET).update(process.argv[1]).digest('hex'))" "$BODY")
curl -s -X POST "$BASE/api/payments/webhook" \
  -H "Content-Type: application/json" \
  -H "x-menuchi-signature: $SIG" \
  -d "$BODY"

# 6) QR code of a public menu URL as SVG
curl -s -o menu-qr.svg "$BASE/api/qr?data=https%3A%2F%2Fmenus.example.com%2Fm%2Fcafe-bahar&size=512"
```
