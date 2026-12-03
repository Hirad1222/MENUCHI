# Contributing to MENUCHI

Thank you for considering contributing to MENUCHI. This document describes how
to set up each component, the conventions used across the monorepo, what CI
expects, and how to sign your commits (DCO).

## Repository layout

```
MENUCHI/
  android/       Android app (Kotlin + Jetpack Compose, Clean Architecture + MVVM)
  backend/       REST API (Node.js + TypeScript + Express + Prisma + PostgreSQL)
  admin-panel/   Operator console (React 18 + Vite 5 + TypeScript)
  deploy/        docker-compose.yml + Caddyfile
  docs/          ARCHITECTURE · API · DOMAIN_SETUP · PAYMENT_SETUP ·
                 DEPLOYMENT · TESTING
  .github/       CI workflows (android-ci, backend-ci, admin-ci)
```

Each top-level component is owned independently; changes in one component
should not require coordinated changes in the others unless the API contract
(docs/API.md) changes — contract changes must update the docs and all
consumers in the same PR.

## Development setup

### Backend (port 4000)

```bash
cd backend
cp .env.example .env          # at minimum set DATABASE_URL and JWT_SECRET (32+ chars)
npm install
npx prisma generate
npm run dev                   # http://localhost:4000
npm test                      # unit tests — no database required
```

Integration tests need a Postgres instance: `docker compose up -d postgres`,
then run with `TEST_DATABASE_URL` pointing at it (see docs/TESTING.md).

### Admin panel

```bash
cd admin-panel
cp .env.example .env          # VITE_API_BASE_URL=http://localhost:4000
npm install
npm run dev                   # http://localhost:5173
npm run build                 # tsc --noEmit && vite build
npm run typecheck
```

### Android

Open `android/` in Android Studio (JDK 17+), or use the command line:

```bash
cd android
./gradlew :app:assembleDebug
./gradlew test
```

Room instrumented tests need an emulator/device:
`./gradlew :data:connectedDebugAndroidTest`.

## Code style

- **Kotlin**: official Kotlin style guide; Compose UI in the `ui`/`app`
  modules; domain logic stays pure (no Android framework types in `domain`).
- **TypeScript**: strict mode everywhere; no `any` in public signatures;
  errors are thrown as typed error classes (e.g. `ApiError` in the admin
  panel) and rendered through shared UI states (loading / error / empty).
- **No fake data.** Pages, tests and docs must never embed mock success
  responses for payments, DNS verification, TLS or publishing. Unavailable
  integrations fail loudly (e.g. `503` when the payment gateway is not
  configured) and are documented.
- **No secrets.** Merchant IDs, gateway keys and signing secrets only live in
  server-side environment variables — never in the Android app, never in the
  SPA bundle, never committed.
- **Localization**: user-facing Android strings exist in both
  `values/strings.xml` (English) and `values-fa/strings.xml` (Persian).

## Commits and branches

- Feature branches: `feat/...`, `fix/...`, `docs/...`, `chore/...`.
- Commit messages follow Conventional Commits:
  `feat:`, `fix:`, `docs:`, `test:`, `refactor:`, `chore:`.
- Keep one logical change per commit; the PR description should state what
  changed, why, and how it was tested.

## Developer Certificate of Origin (DCO)

All commits must be signed off to certify that you have the right to submit
the code under the repository's MIT license (DCO 1.1, the same process used
by the Linux kernel and many CNCF projects). Add the `Signed-off-by` line to
every commit:

```bash
git commit -s -m "feat: add sandbox gateway guard for production"
```

which produces a trailer like:

```
Signed-off-by: Your Name <you@example.com>
```

PRs containing unsigned commits cannot be merged.

## Testing expectations

CI runs on every push and PR (see `.github/workflows/`):

| Workflow | Trigger | Runs |
| --- | --- | --- |
| `android-ci.yml` | `android/**` | `:app:assembleDebug`, `:app:testDebugUnitTest`, `:core:test`; uploads the debug APK artifact |
| `backend-ci.yml` | `backend/**` | `npm ci`, `npx prisma generate`, `npm run build`, `npm test` |
| `admin-ci.yml` | `admin-panel/**` | `npm ci`, `npm run build`, `npx tsc --noEmit` |

Before opening a PR, run locally at minimum:

- Backend: `npm test` and `npx tsc --noEmit` (bug fixes and features come with
  unit tests in `backend/tests/`).
- Admin panel: `npm run build`.
- Android: `./gradlew test` for touched modules.

## PR checklist

- [ ] `npm test` + `npx tsc --noEmit` pass in `backend/`
- [ ] `npm run build` passes in `admin-panel/`
- [ ] Android unit tests pass for touched modules; APK assembles
- [ ] New/changed endpoints are reflected in `docs/API.md`
- [ ] Schema changes include a Prisma migration
- [ ] No secrets, no fake success paths, no TODO/placeholder text
- [ ] English + Persian strings updated for user-facing Android changes
- [ ] Commits are DCO-signed (`Signed-off-by`)

## License

By contributing, you agree that your contributions are licensed under the MIT
License covering this repository, and you certify compliance with the DCO as
above.
