# APK Builder — Menu to Standalone Android App

Turn a MENUCHI menu into a standalone, installable Android APK through a real
server-side Gradle build. The feature is **free for every user (FREE and PRO)**:
no account, no subscription check — builds are anonymous.

## How it works

```
Android app                        Build server
-----------                        ------------
1. renders menu HTML (light+dark)  │
   with images embedded as data:   │  (app owns images → highest fidelity)
2. POST /api/apk-builds  ──────────►  2. validates, stores build row + token
3. polls GET /apk-builds/:id       │  3. sequential worker:
   (progress % + stage)  ◄─────────│     - copies backend/apk-template project
4. READY → download URL            │     - injects appId, name, colors, icon,
   (browser download)              │       menu HTML into assets/
                                   │     - ./gradlew :app:assembleRelease
                                   │     - signs + verifies (apksigner)
                                   │     - stores APK, marks READY
```

The generated wrapper app:

- renders **only that business's menu** (bundled HTML, zero network content),
- is fully offline (assets only), with light/dark variants chosen from system
  night mode,
- is RTL-ready (the HTML carries `dir`/`lang` for fa/en),
- gets a unique `applicationId` (`ir.menuchi.menu.<name>.<hash>`) so different
  businesses install side-by-side, while **rebuilds of the same build keep the
  same id** so updates install over the previous version,
- has no AndroidX dependencies — builds are fast and the APK is ~11 KB.

## Server requirements

| Component | Notes |
| --- | --- |
| JDK 17 | `JAVA_HOME` or on PATH |
| Android SDK | platform 34 + build-tools 34.0.0, `ANDROID_HOME` set |
| Gradle | none — the template ships its own Gradle 8.9 wrapper |
| Disk | ~1 GB SDK cache + ~50 MB per build (auto-expired) |

Environment variables (see `.env.example`):

```
APK_BUILDER_ENABLED=true
ANDROID_HOME=/opt/android-sdk
JAVA_HOME=/usr/lib/jvm/temurin-17
APK_BUILDS_DIR=data/apk-builds        # workspace + artifacts (gitignored)
APK_BUILD_TTL_HOURS=168               # artifacts deleted after 7 days
APK_TEMPLATE_DIR=                     # optional override of the template path
APK_SIGNING_KEYSTORE=                 # optional; auto-generated when empty
APK_SIGNING_STORE_PASSWORD=
APK_SIGNING_KEY_ALIAS=menuchi-wrapper
APK_SIGNING_KEY_PASSWORD=
```

**Honest failure policy:** without `ANDROID_HOME` the server does NOT pretend
to build — every request fails fast with
`"Build server is not configured for Gradle builds: set ANDROID_HOME…"`, and
the Android app surfaces that message.

Signing: when `APK_SIGNING_KEYSTORE` is empty, the server generates one
wrapper keystore under `APK_BUILDS_DIR/keystore` on first build and reuses it
forever, so all wrapper APKs from one server share a signature (update
installs keep working). Back that keystore up.

## API (anonymous, token-isolated)

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/apk-builds` | Create a build: `{appName, menuHtmlLight, menuHtmlDark?, iconBase64?, locale}` → `201 {id, accessToken, pollUrl}` |
| GET | `/api/apk-builds/:id?token=` | Poll `{status, stage, progress, error?, downloadUrl?}` |
| GET | `/api/apk-builds/:id/download?token=` | Stream the signed APK (`200`) or `404` until READY |

- The access token (64 hex chars) is returned once by POST; only its SHA-256
  hash is stored. Every poll/download must present it — nobody can enumerate
  or download another client's APK.
- Rate limits: 10 builds/hour/IP (`RATE_LIMITED` otherwise), global limiter
  applies as usual.
- Body limit: 12 MB JSON (menu HTML with embedded images ~1–6 MB).
- Artifacts expire after `APK_BUILD_TTL_HOURS`; cleanup runs on every create.

## Testing

- Backend unit tests: `tests/apkbuild.test.ts` (validation, token isolation,
  honest fail-fast without SDK, expiry cleanup) — no database needed.
- End-to-end pipeline check (real Gradle build on a machine with the SDK):

  ```bash
  ANDROID_HOME=/opt/android-sdk JAVA_HOME=/usr/lib/jvm/temurin-17 \
    npx tsx scripts/build-test-wrapper.ts
  ```

  It generates a wrapper for a fixture Persian menu, runs the real
  `assembleRelease`, verifies the signature and prints the APK + sha256.

## Android app side

- New screen "ساخت اپلیکیشن (APK)" (per-menu: Menus → app icon; or Export →
  "ساخت اپ"), showing live progress (preparing → uploading → server stages →
  ready), a download button (opens browser/DownloadManager) and rebuild.
- The last build (server URL + id + token) is stored locally, so leaving the
  screen or a process death never loses a running build.
- All failures are typed and localized (fa/en): unreachable server, HTTP
  errors (with server-provided detail), invalid URL, preparation problems.
