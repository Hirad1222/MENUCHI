# Security Policy

## Supported versions

MENUCHI has no packaged releases yet. Security fixes are made on the `main`
branch — always build/run from the latest `main`. If tagged releases appear,
the latest tag and `main` will both receive fixes.

## Reporting a vulnerability

**Do not open a public GitHub issue for security problems.**

Report privately using GitHub's **"Report a vulnerability"** feature on this
repository (Security tab), or contact the maintainers directly through a
private channel. Include:

- A description of the issue and its impact
- Steps to reproduce, or a proof of concept
- Affected component (`android` / `backend` / `admin-panel`) and the commit
  you tested against

You will receive an acknowledgment within 72 hours. Critical issues are aimed
to be fixed within 7 days; reporters are credited in the fix notes unless
anonymity is requested. Please give maintainers a reasonable window to patch
before public disclosure.

## In scope

The following areas are the project's security-critical surface. Reports
about them are especially welcome:

1. **Authentication & sessions** — `POST /api/auth/register`, `POST
   /api/auth/login`, `GET /api/me`: JWT issuance/validation, password
   handling, token leakage, session expiry behavior.
2. **Payments webhook signature** — `POST /api/payments/webhook` with the
   `x-menuchi-signature` HMAC-SHA256 header: signature bypass, replay
   (idempotency via the `eventRef` unique constraint), amount/status tampering,
   and the server-side `POST /api/payments/:id/verify` path.
3. **Domain verification** — `POST /api/domains`, `POST
   /api/domains/:id/verify` (DNS TXT `_menuchi-verify.<hostname>` =
   `menuchi-verify=<token>`), and host-based routing activation: anything that
   would let a hostname be claimed, activated or re-pointed without owning its
   DNS.
4. **RBAC & access control** — `ADMIN`/`SUPERADMIN` gating on `/api/admin/*`
   (including role changes via `PATCH /api/admin/users/:id/role` being
   SUPERADMIN-only), ownership scoping on businesses/menus/categories/products/
   domains/payments, and audit-log completeness for privileged mutations.

Out of scope: scanning your own self-hosted instance for generic
infrastructure issues you introduced (weak server passwords, missing host
firewall rules you control), and social engineering.

## Security design rules enforced in this codebase

These invariants are part of MENUCHI's security model; pull requests that
weaken them are rejected:

1. No payment-gateway credentials or signing secrets inside the Android app
   or the admin-panel bundle. Secrets live only in backend environment
   variables.
2. Payments are never trusted from the client. Subscription activation
   happens exclusively after server-side gateway verification or an
   HMAC-SHA256-signed webhook; webhooks are idempotent via
   `WebhookEvent(eventRef)` so replay cannot double-extend a subscription.
3. A domain must pass DNS TXT ownership verification before it can route to
   a menu; hostnames are unique, and disconnecting re-triggers verification
   before re-activation (anti-hijack). See docs/DOMAIN_SETUP.md.
4. `/api/admin/*` requires the ADMIN role; role changes require SUPERADMIN;
   every privileged mutation is recorded in the audit log.
5. All data access is ownership-scoped: a user's queries can only touch
   their own businesses, menus, domains, payments and analytics.

## Self-hosting hardening

- Use long random values for `JWT_SECRET` and `PAYMENTS_WEBHOOK_SECRET`
  (32+ bytes) and rotate them if staff change; see docs/DEPLOYMENT.md for the
  full hardening checklist.
- Never enable `PAYMENTS_SANDBOX=true` in production.
- Serve the backend, public menus and admin panel behind TLS.
