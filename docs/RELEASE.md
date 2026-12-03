# Releasing MENUCHI (Android APK)

This document describes how MENUCHI release builds are produced, signed, and
published to GitHub Releases.

## Overview

- Every push to a tag `vX.Y.Z` triggers the **Release** workflow
  (`.github/workflows/release.yml`).
- The workflow runs the Android unit tests, builds `:app:assembleRelease`,
  verifies the APK signature, and (when signing secrets are configured)
  attaches `MENUCHI-vX.Y.Z.apk` + `MENUCHI-vX.Y.Z.apk.sha256` to the GitHub
  Release for that tag.
- If signing secrets are **not** configured, the workflow still builds and
  tests a release APK (signed with the auto-generated debug key) but only
  publishes it as a workflow artifact — it never replaces a signed release
  asset.

## 1. Create the release keystore (one time)

```bash
keytool -genkeypair -v \
  -keystore menuchi-release.keystore \
  -alias menuchi \
  -keyalg RSA -keysize 2048 -validity 10000 \
  -storepass "$STORE_PASS" -keypass "$KEY_PASS" \
  -dname "CN=MENUCHI Release, OU=MENUCHI, O=MENUCHI, L=Tehran, C=IR"
```

Rules:

- The keystore must **never** be committed. `android/.gitignore` already
  excludes `*.keystore`, `*.jks`, and `keystore.properties`.
- Losing the keystore means users cannot install future updates over an
  existing installation (Android rejects updates signed with a different
  key). Back it up safely.

## 2. Local signed build

Create `android/keystore.properties` (gitignored):

```properties
storeFile=/absolute/path/to/menuchi-release.keystore
storePassword=...
keyAlias=menuchi
keyPassword=...
```

Then:

```bash
cd android
./gradlew :app:assembleRelease :app:testDebugUnitTest
# output: app/build/outputs/apk/release/app-release.apk
```

Verify before distributing:

```bash
$ANDROID_HOME/build-tools/34.0.0/apksigner verify --print-certs app-release.apk
$ANDROID_HOME/build-tools/34.0.0/aapt dump badging app-release.apk | head -3
sha256sum app-release.apk
```

Without `keystore.properties`, `assembleRelease` falls back to the **debug**
signing key so the build always produces an installable APK for local
verification. Debug-signed builds are for testing only — do not distribute
them as updates to a release-signed installation.

## 3. Configure CI signing (repository secrets)

Repository → Settings → Secrets and variables → Actions:

| Secret                     | Value                                   |
| -------------------------- | --------------------------------------- |
| `ANDROID_KEYSTORE_BASE64`  | `base64 -w0 menuchi-release.keystore`   |
| `ANDROID_KEYSTORE_PASSWORD`| keystore password                       |
| `ANDROID_KEY_ALIAS`        | `menuchi`                               |
| `ANDROID_KEY_PASSWORD`     | key password                            |

## 4. Cutting a release

1. Bump `versionCode` and `versionName` in `android/app/build.gradle.kts`.
2. Update the changelog in the release notes.
3. Commit, tag, and push:

   ```bash
   git tag -a vX.Y.Z -m "MENUCHI vX.Y.Z"
   git push origin vX.Y.Z
   ```

4. The Release workflow builds and (with secrets configured) uploads
   `MENUCHI-vX.Y.Z.apk` and its `.sha256` to the GitHub Release for the tag.
5. Create/edit the release notes with
   `gh release edit vX.Y.Z --notes "..."` if needed.

## 5. Signature compatibility

All published APKs for end users must be signed with the **same** release key.
 Mixing debug-signed and release-signed builds breaks update installs
 (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Users upgrading from a debug build
 must uninstall first.
