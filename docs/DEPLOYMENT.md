# MENUCHI Deployment Guide

Full operations guide for self-hosting the MENUCHI publishing platform:
compose stack, migrations, seeding, reverse proxies, DNS, backups, upgrades,
health checks, logs, scaling and a hardening checklist.

The stack consists of:

| Service | Image | Purpose |
| --- | --- | --- |
| `postgres` | `postgres:16-alpine` | PostgreSQL database (Prisma) |
| `backend` | built from `backend/Dockerfile` | Express REST API, port **4000** |
| `admin-panel` | built from `admin-panel/Dockerfile` | React SPA served by nginx; `/api/` proxied to `backend:4000` |
| `caddy` (optional) | `caddy:2` | TLS edge for the public menu domains |

The compose file lives at `backend/docker-compose.yml`; run `docker compose`
commands from the `backend/` directory (it also builds the admin panel from
`../admin-panel`).

## 1. Prerequisites

- A Linux server (2 vCPU / 2 GB RAM is a sensible minimum for small
  deployments), Docker Engine + compose plugin.
- A domain you control for `PUBLIC_MENU_BASE_DOMAIN` (e.g.
  `menus.example.com`) and one for the API/admin panel (e.g.
  `api.example.com`, `admin.example.com`).
- DNS `A`/`AAAA` records pointing those names at your server.
- Ports 80/443 open; backend and postgres do **not** need to be exposed.

## 2. Environment setup

```bash
git clone https://github.com/Hirad1222/MENUCHI.git
cd MENUCHI/backend

# backend/.env.example is the annotated source of truth for backend variables;
# the root .env.example only points at the component samples.
cp .env.example .env
```

At minimum in `backend/.env` set:

```bash
DATABASE_URL="postgresql://menuchi:<strong-password>@postgres:5432/menuchi?schema=public"
JWT_SECRET="<64+ random bytes>"              # REQUIRED, 32+ chars in production
CORS_ORIGINS="https://admin.example.com"     # browser origins allowed to call the API
PUBLIC_MENU_BASE_DOMAIN="menus.example.com"  # CNAME target for subdomain customers
SUBSCRIPTION_MONTHLY_PRICE_IRR="490000"      # PRO price in rials
ZARINPAL_MERCHANT_ID="..."                   # real gateway; unset => checkout 503
PAYMENTS_SANDBOX="false"                     # NEVER true in production
PAYMENTS_WEBHOOK_SECRET="<64+ random bytes>" # HMAC-SHA256 for payment webhooks
```

In `admin-panel/.env` (or as a build arg) set:

```bash
VITE_API_BASE_URL="https://api.example.com"  # what the admin panel's browser calls
```

## 3. Start the stack

```bash
cd backend
docker compose up -d --build     # postgres + backend + admin-panel
docker compose ps
```

## 4. Apply migrations

```bash
docker compose exec backend npx prisma migrate deploy
```

Run this after every upgrade that ships new migrations.

## 5. Seed the first SUPERADMIN

The admin panel has no self-registration; create the first SUPERADMIN with
the Prisma seed (reads `ADMIN_EMAIL` and `ADMIN_INITIAL_PASSWORD` from
`backend/.env` — set them first, seeding refuses to run when they are
empty):

```bash
cd backend
docker compose exec backend npx prisma db seed
```

## 6. Reverse proxy options

The backend serves public menus (`/public/:slug`, host-routed custom domains)
and the API. Terminate TLS in front of it.

### Option A — Caddy (recommended, automatic TLS)

`deploy/Caddyfile` in this repo provides the baseline. For the base domain
and wildcard subdomains (wildcard certificates require a DNS-01 plugin, e.g.
`caddy-dns/cloudflare`):

```caddyfile
api.example.com {
    reverse_proxy backend:4000
}

admin.example.com {
    reverse_proxy admin-panel:80
}

menus.example.com, *.menus.example.com {
    tls {
        dns cloudflare {env.CLOUDFLARE_API_TOKEN}
    }
    reverse_proxy backend:4000
}
```

Caddy issues and renews Let's Encrypt certificates automatically, including
on-demand certificates for verified custom hostnames (see
[DOMAIN_SETUP.md](DOMAIN_SETUP.md)).

### Option B — nginx + certbot

Wildcard server block for published-menu hostnames:

```nginx
server {
    listen 443 ssl http2;
    server_name api.example.com menus.example.com *.menus.example.com;

    ssl_certificate     /etc/letsencrypt/live/api.example.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/api.example.com/privkey.pem;

    location / {
        proxy_pass http://127.0.0.1:4000;
        proxy_set_header Host $host;              # required for host-based routing
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

A second server block proxies `admin.example.com` to the admin nginx
container (`admin-panel` service, port 80). Obtain certificates:

```bash
certbot certonly --nginx -d api.example.com -d menus.example.com \
  -d "*.menus.example.com" --agree-tos -m ops@example.com
# (wildcard requires the dns-* authenticator plugin of your provider)
```

> Always forward the `Host` header — the backend routes public menus and
> reports TLS state per hostname.

## 7. DNS for PUBLIC_MENU_BASE_DOMAIN

- `menus.example.com` → `A`/`AAAA` record at your server (or the proxy).
- `*.menus.example.com` → same `A`/`AAAA` record, so every customer subdomain
  resolves without per-customer server config.
- Customer subdomains `CNAME` to `menus.example.com`; customer apex domains
  use `A`/`ALIAS` records to the server IP. Full flow:
  [DOMAIN_SETUP.md](DOMAIN_SETUP.md).

## 8. Backups

Schedule a nightly `pg_dump` on the host:

```cron
# /etc/cron.d/menuchi-backup
15 3 * * * root cd /opt/MENUCHI/backend && docker compose exec -T postgres \
  pg_dump -U menuchi menuchi | gzip > /var/backups/menuchi-$(date +\%F).sql.gz && \
  find /var/backups -name 'menuchi-*.sql.gz' -mtime +30 -delete
```

Restore drill (do one before you need it):

```bash
gunzip -c menuchi-2026-01-31.sql.gz | \
  docker compose exec -T postgres psql -U menuchi menuchi
```

Also back up `backend/.env` (secrets) separately and keep it out of any
repository.

## 9. Upgrades

```bash
cd /opt/MENUCHI/backend
git pull --ff-only
docker compose build
docker compose up -d
docker compose exec backend npx prisma migrate deploy   # if migrations changed
docker compose exec backend npx prisma db seed          # only on a fresh install
```

Read the release notes first; migrations are forward-only.

## 10. Health check & monitoring

```bash
curl -fsS https://api.example.com/api/health
```

Point uptime monitoring at this endpoint (it is public and unauthenticated).

## 11. Logs

```bash
docker compose logs -f backend          # follow backend logs
docker compose logs --since 1h postgres
docker compose logs -f admin
```

Privileged mutations (role changes, publishing, domain and payment events)
are additionally recorded in the platform's audit log — view them in the
admin panel (Audit logs) or `GET /api/admin/audit-logs`.

## 12. Scaling notes

- The backend is stateless: run more replicas behind the proxy when needed
  (sessions are JWT-based; nothing is stored in process memory).
- PostgreSQL is the only stateful service — scale vertically first, add
  read replicas or managed Postgres later.
- Analytics events are insert-heavy but aggregated by day; index-friendly.
- Put a CDN in front of public menu pages only if it preserves the `Host`
  header end-to-end.

## 13. Security hardening checklist

- [ ] `JWT_SECRET` and `PAYMENTS_WEBHOOK_SECRET` are 64+ random bytes, unique
      per environment; rotate if staff leave (rotate `JWT_SECRET` → users
      simply re-login).
- [ ] `CORS_ORIGINS` lists only the origins that need browser access (your
      admin panel host); never `*` in production.
- [ ] `PAYMENTS_SANDBOX=false`; sandbox is auto-disabled in production but
      verify it anyway.
- [ ] Rate limits enabled (default) — do not disable the auth/payment
      buckets.
- [ ] Firewall: expose only 80/443 (+ SSH); postgres and backend are
      internal-only (`docker compose` networks, no published ports for
      postgres).
- [ ] Containers run unprivileged; the provided Dockerfiles use non-root
      users where possible — keep `user:` overrides if you add services.
- [ ] TLS everywhere (Caddy automatic, or certbot renewals verified by
      monitoring).
- [ ] Automated off-site backups with a tested restore procedure (§8).
- [ ] `docker compose pull && docker compose up -d` regularly for base-image
      security updates; watch for CVEs in `postgres`/`caddy` images.
- [ ] Serve the admin panel over HTTPS only; treat every browser holding an
      admin JWT as a live admin session.

## APK builder (menu → standalone APK)

The backend can build standalone wrapper APKs. This needs JDK 17 + Android
SDK (platform 34, build-tools 34.0.0) on the server and `ANDROID_HOME` set —
otherwise APK build requests fail fast with an explicit error. Full setup,
signing and API reference: [APK_BUILDER.md](APK_BUILDER.md).
