# MENUCHI

MENUCHI is an open-source, offline-first digital-menu platform for restaurants,
cafés, fast-food chains and hotels. It is a complete monorepo:

- **Android app** — build beautiful digital menus on the phone: menus,
  categories, products, images, theme customization, live preview. The FREE
  edition works **100 % offline** and stores all data in a local Room database.
  The PRO edition additionally talks to the MENUCHI backend to publish menus
  online.
- **Publishing backend** — Node.js + TypeScript (Express + Prisma +
  PostgreSQL) REST API: accounts, online publishing, custom domains with real
  DNS TXT verification and TLS, QR codes, analytics, subscription billing
  (ZarinPal adapter + sandbox gateway) and a webhook-driven payment pipeline.
- **Admin panel** — a React SPA for platform operators (users, menus,
  payments, domains, audit logs).
- **Docs & CI** — full operator/developer documentation and GitHub Actions
  pipelines for all three components.

## FREE vs PRO

| Capability | FREE | PRO |
| --- | --- | --- |
| Unlimited local menus / products / categories / images | ✅ | ✅ |
| Theme customization & live preview | ✅ | ✅ |
| HTML / PDF export of the menu | ✅ | ✅ |
| JSON backup & restore | ✅ | ✅ |
| QR text summary of the menu content | ✅ | ✅ |
| Online publishing (server-rendered public menu + JSON API) | — | ✅ |
| Public URL and **custom domain** with real DNS TXT verification + TLS | — | ✅ |
| QR code of the public URL | — | ✅ |
| Menu analytics (views, product views, clicks) | — | ✅ |
| Subscription billing (PRO_MONTHLY) | — | ✅ |

The FREE edition never requires an account and never transmits data. PRO
publishing is gated server-side: without an ACTIVE subscription the backend
answers `402` to `POST /api/menus/:id/publish` — the client cannot bypass it.

## Architecture overview

```
 ┌─────────────────────────────┐        ┌──────────────────────────────┐
 │       Android app (Kotlin)  │        │   Admin panel (React SPA)    │
 │  FREE: offline menu builder │        │  operator console: users,    │
 │  PRO: publish, domains,     │        │  menus, payments, domains,   │
 │       analytics, subscribe  │        │  audit logs  (JWT + /api/*)  │
 └──────────────┬──────────────┘        └───────────────┬──────────────┘
                │  HTTPS REST + Bearer JWT              │  HTTPS REST
                ▼                                       ▼
 ┌─────────────────────────────────────────────────────────────────────────┐
 │                      Backend (Node.js + TypeScript)                     │
 │   Express REST API · auth (JWT) · businesses · menus · categories ·     │
 │   products · publishing · custom domains (DNS TXT verify, status, TLS   │
 │   probe) · subscriptions & payments (gateway adapters, HMAC webhook) ·  │
 │   analytics · public JSON/HTML menu · QR (SVG) · admin API · audit log  │
 └───────────┬──────────────────────┬───────────────────────┬──────────────┘
             │                      │                       │
    ┌────────▼────────┐   ┌─────────▼─────────┐   ┌─────────▼──────────┐
    │   PostgreSQL    │   │  DNS layer        │   │  TLS layer         │
    │   via Prisma    │   │  TXT/CNAME/A look │   │  probe reports     │
    │                 │   │  (node:dns)       │   │  certs; issuance   │
    └─────────────────┘   └───────────────────┘   │  by Caddy/certbot  │
                                                  └────────────────────┘
                        Self-hosted server (docker compose)
```

## Repository layout

```
MENUCHI/
├── android/            Android Studio project (Kotlin + Compose, Clean Architecture)
│   ├── core/domain/    pure models, repository interfaces, use cases (no framework)
│   ├── core/database/  Room implementation of the persistence interfaces
│   ├── core/common/    Persian digits, price formatting, HTML menu renderer, backup engine
│   ├── core/designsystem/ brand theme, shared Compose components
│   └── app/            screens, ViewModels, navigation, manual DI (AppContainer)
├── backend/            Express + TypeScript + Prisma + PostgreSQL REST API (port 4000)
│   ├── src/            modules: auth, businesses, menus, categories, products,
│   │                   domains, subscriptions, payments, analytics, public,
│   │                   qr, admin + middleware/lib
│   ├── prisma/         schema.prisma + migrations + seed.ts (first SUPERADMIN)
│   └── tests/          vitest suites (unit tests run without a database)
├── admin-panel/        React + Vite admin console (see admin-panel/README.md)
├── deploy/             docker-compose.yml + Caddyfile
├── docs/               ARCHITECTURE, API, DOMAIN_SETUP, PAYMENT_SETUP,
│                       DEPLOYMENT, TESTING
└── .github/workflows/  android-ci.yml, backend-ci.yml, admin-ci.yml
```

## Quickstart

### Android app (FREE edition — offline)

Requirements: Android Studio (or Android SDK + JDK 17).

- Open `android/` in Android Studio and press Run, **or**
- command line:

```bash
cd android
./gradlew :app:assembleDebug          # debug APK in app/build/outputs/apk/debug/
./gradlew test                        # unit tests for all modules
```

No account needed: everything works on-device. PRO screens (publish, domains,
analytics) appear when the app is pointed at a MENUCHI backend.

### Backend

```bash
cd backend
cp .env.example .env                  # set DATABASE_URL, JWT_SECRET, seeding vars
docker compose up -d --build          # postgres + backend + admin panel
docker compose exec backend npx prisma migrate deploy
docker compose exec backend npx prisma db seed   # seeds ADMIN_EMAIL as SUPERADMIN
```

The API listens on port **4000** by default. Seeding reads `ADMIN_EMAIL` and
`ADMIN_INITIAL_PASSWORD` from `backend/.env`. Sanity check: `curl
http://localhost:4000/api/health`.

### Admin panel

```bash
cd admin-panel
cp .env.example .env                  # VITE_API_BASE_URL=http://localhost:4000
npm install
npm run dev                           # http://localhost:5173
```

Sign in with the seeded SUPERADMIN account. Details:
[admin-panel/README.md](admin-panel/README.md).

## Documentation

| Document | Contents |
| --- | --- |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | Android layering, backend pipeline, data model, provider adapters, security model |
| [docs/API.md](docs/API.md) | Complete endpoint reference, error format, pagination, HMAC webhook signing, curl examples |
| [docs/DOMAIN_SETUP.md](docs/DOMAIN_SETUP.md) | The 10-step custom-domain flow: TXT verification, CNAME/A records, TLS via Caddy/certbot |
| [docs/PAYMENT_SETUP.md](docs/PAYMENT_SETUP.md) | Subscription lifecycle, ZarinPal configuration, sandbox mode, webhook integration |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | Ops guide: compose, migrations, proxies, DNS, backups, upgrades, hardening checklist |
| [docs/TESTING.md](docs/TESTING.md) | How to run every test suite and what CI enforces |

## Testing

```bash
# Android (requires Android SDK)
cd android && ./gradlew test                       # JVM unit tests, all modules
cd android && ./gradlew :core:database:connectedDebugAndroidTest   # Room tests, needs emulator

# Backend (unit tests need NO database)
cd backend && npm test
# integration tests: docker compose up -d postgres, then TEST_DATABASE_URL=... npm test

# Admin panel
cd admin-panel && npm run build && npm run typecheck
```

## Project status (honest accounting)

- This repository is a **source-complete monorepo**: the Android app, backend,
  admin panel, deployment assets, documentation and CI are all present.
- CI builds and tests every push: Android CI assembles the debug APK and runs
  unit tests; backend CI runs `prisma generate`, the TypeScript build and the
  vitest suite; admin CI runs the production build and `tsc --noEmit`.
- **No APK or binaries are committed.** Android builds require the Android
  SDK — use GitHub Actions (the workflow publishes the APK as a CI artifact)
  or Android Studio locally.
- Backend **unit tests run without a database**; integration tests spin up the
  compose Postgres and use `TEST_DATABASE_URL`.
- There are no packaged releases yet; clone and build from source.

## Security & privacy

- **FREE edition: data stays on the device.** Menus, products and images live
  in the local Room database; nothing is uploaded and there is **no telemetry,
  no tracking, no third-party analytics SDK** in the app.
- The backend collects only what it must: account data you register, menu
  content you publish, and aggregate analytics events for published menus.
- Security-relevant mechanisms are real, not simulated: bcrypt password
  hashing, JWT access tokens, RBAC (USER/ADMIN/SUPERADMIN) with ownership
  scoping, HMAC-SHA256 payment webhooks with idempotency, DNS TXT domain
  ownership verification, and an audit log for privileged actions. See
  [SECURITY.md](SECURITY.md) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## License

MIT — see [LICENSE](LICENSE). **The MIT license does NOT mean the PRO hosted
service is free — you host your own backend, and payment gateways require your
own credentials.** Running the publishing platform means running your own
server, database, DNS/TLS setup and ZarinPal merchant account.

---

## خلاصهٔ فارسی

منوچی یک سامانهٔ متن‌بازِ ساخت منوی دیجیتالِ «آفلاین‌اول» برای رستوران‌ها و کافه‌هاست. نسخهٔ رایگان اپلیکیشن اندروید کاملاً آفلاین کار می‌کند: منوها، دسته‌ها، محصولات، تصاویر، شخصی‌سازی تم، پیش‌نمایش زنده، خروجی HTML و PDF و پشتیبان‌گیری JSON همه روی خود دستگاه ذخیره می‌شوند و هیچ داده‌ای ارسال نمی‌شود. نسخهٔ حرفه‌ای (PRO) با اتصال به بک‌اندِ خودمیزبان، انتشار آنلاین منو با نشانی عمومی یا دامنهٔ اختصاصی (با تأیید واقعی مالکیت از طریق رکورد DNS TXT و گواهی TLS)، کد QR، آمار بازدید و اشتراک ماهانه را اضافه می‌کند. این مخزن شامل اپلیکیشن اندروید (Kotlin + Compose)، بک‌اند Node.js/TypeScript با Prisma و PostgreSQL، پنل مدیریت React، فایل‌های استقرار Docker و مستندات کامل است. مجوز MIT فقط سورس‌کد را آزاد می‌کند؛ میزبانی سرویس PRO، تأمین سرور و گواهی TLS و اعتبار درگاه پرداخت بر عهدهٔ خودِ شماست.
