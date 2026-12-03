# MENUCHI Custom-Domain Setup (PRO)

This guide walks through the complete 10-step flow that takes a published PRO
menu from *"menu.customer-cafe.com is my dream"* to *"it loads over HTTPS on
my own hostname"*. It is written for PRO operators (restaurant owners) and
self-hosters running the platform.

Prerequisites:

- A PRO subscription (ACTIVE — publishing and domains are PRO features).
- A published menu (see the publish endpoint in [API.md](API.md)).
- Control over the DNS zone of the domain you want to attach.
- The backend's `PUBLIC_MENU_BASE_DOMAIN` configured (e.g.
  `menus.example.com`) — subdomain customers point their CNAME at it.
- A reverse proxy in front of the backend that terminates TLS (Caddy or
  nginx — examples below).

---

## Step 1 — Add the domain

In the app (Domains screen) or via the API:

```bash
curl -X POST "$BASE/api/domains" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"menuId":"<your-menu-id>","hostname":"menu.customer-cafe.com"}'
```

- Hostnames are **unique platform-wide**: a second request for the same
  hostname returns `409` — duplicate binding is impossible by design.
- The backend creates the `Domain` and a
  `DomainVerificationChallenges` row and issues a **verification token**.
- `404` means the menu is not yours; `422` means the hostname is malformed.

## Step 2 — Verification token issued

The response includes the challenge data. Internally the domain starts in
`PENDING` state and cannot route traffic yet. Keep the token at hand — the
app also shows it on the domain status screen at any time.

## Step 3 — The required DNS TXT record

Create a TXT record in your DNS provider:

| Field | Value |
| --- | --- |
| Record type | `TXT` |
| Name / host | `_menuchi-verify.menu.customer-cafe.com` |
| Value | `menuchi-verify=<token>` |

(`_menuchi-verify.<hostname>` must contain `menuchi-verify=<token>` exactly —
one TXT record, value prefixed with `menuchi-verify=`.)

Most providers make this look like: host `_menuchi-verify` (or
`_menuchi-verify.menu` depending on how the provider splits zones), type
`TXT`, value `menuchi-verify=<token>`.

## Step 4 — You configure DNS

In addition to the TXT record from step 3, point the hostname itself at the
platform. Two cases:

- **Subdomain** (`menu.customer-cafe.com`) → `CNAME` record:

  ```
  menu.customer-cafe.com.  CNAME  menus.example.com.
  ```

  where `menus.example.com` is the platform's `PUBLIC_MENU_BASE_DOMAIN`.

- **Apex domain** (`customer-cafe.com`, cannot use CNAME at the zone apex) →
  one of:
  - `A` record pointing at the server's public IPv4 address
    (the backend exposes an `A` target for this mode), or
  - `ALIAS`/`ANAME` record (offered by providers like Cloudflare/NS1) that
    resolves the apex to the platform's hostname.

DNS propagation can take minutes to hours (TTL dependent).

## Step 5 — The backend performs a REAL TXT lookup

`POST /api/domains/:id/verify` (or the app's "Verify" button) triggers a real
DNS TXT lookup of `_menuchi-verify.<hostname>` using `node:dns` against live
DNS — there is **no simulation**. If the record contains
`menuchi-verify=<token>`, the domain is marked verified. If DNS has not
propagated yet, verification fails with an explicit error; retry later.

This proof-of-ownership step is mandatory: **a hostname can never route to a
menu before its DNS TXT challenge passes** (anti-hijack — you cannot claim a
name you don't control).

## Step 6 — CNAME / A guidance (recap)

- Subdomains → `CNAME PUBLIC_MENU_BASE_DOMAIN` (e.g. `menus.example.com`).
- Apex domains → `A` record to the server IP, or `ALIAS`/`ANAME` if your
  provider supports it. CNAME flattening at the apex is equivalent to
  `ALIAS`.
- Do **not** proxy/CDN the hostname in ways that strip the TXT record or
  alter the `Host` header before it reaches the platform.

## Step 7 — Check status (DNS propagation + TLS state)

```bash
curl -H "Authorization: Bearer $TOKEN" "$BASE/api/domains/$DOMAIN_ID/status"
```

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

`dns.txtFound` / `cnameFound` tell you whether propagation completed;
`tls` reports the **real certificate state** observed by a TLS probe of your
hostname (issuance itself is your reverse proxy's job — step 9).

## Step 8 — Routing activates

Once verified, the backend's host-based routing serves your menu for requests
whose `Host` header is your hostname. The public menu page is normally at
`/public/<slug>` on the base domain; on an active custom domain the backend
resolves the hostname to its menu directly.

Reverse-proxy snippets (route everything for published menu hosts to the
backend on port 4000):

**Caddy** (`deploy/Caddyfile` in this repo):

```caddyfile
menus.example.com {
    reverse_proxy 127.0.0.1:4000
}
```

**nginx** (wildcard server name for subdomain customers):

```nginx
server {
    listen 443 ssl http2;
    server_name menus.example.com *.menus.example.com;

    ssl_certificate     /etc/letsencrypt/live/menus.example.com/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/menus.example.com/privkey.pem;

    location / {
        proxy_pass http://127.0.0.1:4000;
        proxy_set_header Host $host;              # required: host-based routing
        proxy_set_header X-Forwarded-For $proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto $scheme;
    }
}
```

> The `Host` header **must** be forwarded (`proxy_set_header Host $host;`) —
> the backend matches menus by hostname.

## Step 9 — TLS: probe reports, proxy issues

Architecture: the **backend never issues certificates**. It probes your
hostname over TLS and reports the observed state (`reachable`, `validUntil`,
`issuer`) in the status endpoint. Certificate issuance belongs to the reverse
proxy:

**Caddy — wildcard for the base domain** (wildcard certs require a DNS-01
challenge, so configure a DNS provider plugin, e.g. Cloudflare):

```caddyfile
{
    # DNS provider module for wildcard certificates, e.g.:
    # caddy-dns/cloudflare (install via xcaddy or a custom build)
}

menus.example.com, *.menus.example.com {
    tls {
        dns cloudflare {env.CLOUDFLARE_API_TOKEN}
    }
    reverse_proxy 127.0.0.1:4000
}
```

**Caddy — on-demand TLS for individual custom hostnames** (issue a
certificate the first time a verified customer hostname is requested):

```caddyfile
{
    on_demand_tls {
        # ask-url must answer whether a hostname may get a certificate.
        # Point it at your own small guard service or the platform operator's
        # allow-list endpoint — it must reflect the verified-domain list.
        ask https://ops.example.com/menuchi-domain-allowlist
    }
}

https:// {
    tls {
        on_demand
    }
    reverse_proxy 127.0.0.1:4000
}
```

**certbot + nginx — certificate per custom hostname:**

```bash
certbot certonly --nginx \
  -d menu.customer-cafe.com \
  --agree-tos -m ops@example.com --no-eff-email
# renewals: systemd timer certbot.timer (installed by default)
```

Then add an nginx `server` block for that hostname with the issued
certificate (same `proxy_pass` block as step 8). Until a certificate exists,
the TLS probe honestly reports `reachable: false` / missing validity —
visitors will get a TLS error, which is correct behavior, not a bug.

## Step 10 — Publish, disconnect, rotate

- **Publish**: with the domain verified, routing active and TLS in place,
  your menu is served on your hostname. Re-check
  `GET /api/domains/:id/status` until `active: true`.
- **Disconnect**: deleting the domain binding
  (`DELETE /api/domains/:id`) removes the hostname routing. Your DNS records
  stay in your zone — remove them there too.
- **Rotate / re-attach**: after a disconnect, re-adding the same hostname
  issues a **new verification token** and requires TXT re-verification
  before activation. A stale, previously-verified binding can never be
  silently re-activated (anti-hijack).

---

## Security notes

- **Duplicate-binding prevention**: hostnames are unique platform-wide;
  `POST /api/domains` returns `409` for an existing hostname, so two menus
  can never claim one name.
- **Anti-hijack**: activation requires the TXT challenge
  (`_menuchi-verify.<hostname>` = `menuchi-verify=<token>`) to pass against
  live DNS. Verification happens again after disconnect/re-attach, so
  takeover of a hostname after a lapsed binding requires proving DNS control
  again.
- **Forward the `Host` header** in every proxy in front of the backend —
  host-based routing and TLS reporting depend on it.
- Keep `PUBLIC_MENU_BASE_DOMAIN` under your control; it is the CNAME target
  you advertise to subdomain customers. If it changes, customer CNAMEs must
  change with it.
