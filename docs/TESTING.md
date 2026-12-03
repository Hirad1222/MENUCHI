# Testing MENUCHI

How to run every test suite in the monorepo, what each suite covers, and
what CI enforces on every push.

## Android (requires the Android SDK)

The Android project is JVM-testable without a device for all pure logic;
only Room instrumented tests need an emulator.

| Suite | Command | Needs |
| --- | --- | --- |
| All JVM unit tests (every module) | `./gradlew test` | JDK 17, Android SDK |
| App module unit tests (ViewModels, publish gate) | `./gradlew :app:testDebugUnitTest` | JDK 17, Android SDK |
| `:core:common` tests (HTML renderer, Persian digits, price formatting) | `./gradlew :core:common:test` | JDK 17 |
| Room instrumented tests (`:core:database`) | `./gradlew :core:database:connectedDebugAndroidTest` | Emulator or device |
| Debug APK assembly | `./gradlew :app:assembleDebug` | JDK 17, Android SDK |

Run inside `android/` (or with `-p android`). Unit tests use fakes for every
repository interface (no mocking framework required for the domain layer);
ViewModel tests run on test dispatchers via a `MainDispatcherRule`.

Room tests validate entities/DAOs/converters against a real SQLite runtime
and therefore need `connectedDebugAndroidTest` on an emulator — they are not
part of CI (no emulator there).

## Backend (Node.js + TypeScript + vitest)

Unit tests run **without any database** — repositories, DNS resolvers and
gateways are injected fakes:

```bash
cd backend
npm test            # vitest run — unit suites, no DB required
npx tsc --noEmit    # typecheck
npm run build       # tsc build (also runs in CI before tests)
```

Coverage of the unit suites (see `backend/tests/`):

- auth: registration/login flows, password hashing, token issuance
- payments: checkout, webhook HMAC signature validation and idempotency
  (`WebhookEvents.eventRef`), server-side verify paths
- domains: DNS TXT verification (`_menuchi-verify.<host>` =
  `menuchi-verify=<token>`) with injected DNS resolvers, anti-hijack rules
- subscriptions: lifecycle transitions (`ACTIVE`/`PAST_DUE` 7-day grace/
  `EXPIRED`/`CANCELED`)
- public menu rendering and slug rules
- boot smoke test: the app boots and wires the route modules

### Integration tests (database required)

Integration suites exercise Prisma against a real PostgreSQL:

```bash
docker compose up -d postgres       # or any Postgres you control
cd backend
export TEST_DATABASE_URL="postgresql://menuchi:menuchi@localhost:5432/menuchi_test?schema=public"
npm test                            # suites that detect TEST_DATABASE_URL run against it
npx prisma migrate deploy           # schema up to date for the test DB
```

`TEST_DATABASE_URL` must point at a **disposable** database; integration
tests clean up their own data but are not written to preserve it.

## Admin panel (React + Vite + TypeScript)

The admin panel's verification is a strict typecheck plus a full production
build (which also typechecks):

```bash
cd admin-panel
npm install
npm run typecheck   # tsc --noEmit
npm run build       # tsc --noEmit && vite build -> dist/
```

The panel contains **no snapshot/UI unit tests and no mock data**: its
correctness contract is the typecheck plus real-build success; behavior
against a live backend is validated manually against
[docs/API.md](API.md).

## What CI enforces

Three GitHub Actions workflows run on every push and PR (paths-filtered):

| Workflow | Path filter | Steps |
| --- | --- | --- |
| `.github/workflows/android-ci.yml` | `android/**` | Temurin JDK 17; `./gradlew :app:assembleDebug :app:testDebugUnitTest :core:common:test --stacktrace` in `android/`; uploads `app-debug.apk` (retention 14 days) |
| `.github/workflows/backend-ci.yml` | `backend/**` | Node 20 (npm cache); `npm ci`; `npx prisma generate`; `npm run build`; `npm test` in `backend/` |
| `.github/workflows/admin-ci.yml` | `admin-panel/**` | Node 20 (npm cache); `npm ci`; `npm run build`; `npx tsc --noEmit` in `admin-panel/` |

Notes:

- CI runs the backend **unit** suite only (no emulator, no database service
  is attached); integration tests stay a local/CI-optional exercise.
- CI builds the Android debug APK as an artifact — no APKs are committed to
  the repository.
- A PR is mergeable when all three workflows (for touched components) are
  green plus the DCO sign-off.
