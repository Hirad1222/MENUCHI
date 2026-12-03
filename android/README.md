# MENUCHI · Android Workspace

MENUCHI (منوچی) is an offline-first digital menu platform for restaurants. This directory holds the
Android Gradle workspace: the application shell lives in `:app`, and every reusable building block
lives in a `:core:*` module. The Android app is fully usable without a network connection — menus,
business profile and theme settings are stored locally in Room — and it can export a standalone
HTML menu or a JSON backup from pure-Kotlin code in `:core:common`.

## Requirements

- **JDK 17** — Android Studio bundles one; select it under *Settings › Build, Execution,
  Deployment › Build Tools › Gradle › Gradle JDK*.
- **Android Studio Koala (2024.1) or newer**, or any environment with the Android SDK for API 34
  installed and `ANDROID_HOME` set.
- **No local Gradle installation is required.** The Gradle wrapper (Gradle 8.9) is committed in
  `gradle/wrapper/`, including `gradlew`, `gradlew.bat` and `gradle-wrapper.jar`; the first build
  downloads the distribution automatically.

## Build & test

```bash
# Debug APK
./gradlew :app:assembleDebug

# All JVM unit tests across every module
./gradlew test

# Unit tests for a single module
./gradlew :core:common:test

# Release build
./gradlew :app:assembleRelease
```

Opening the folder in Android Studio and pressing *Run* works out of the box; the first sync
resolves dependencies from Google Maven and Maven Central (the only two repositories configured,
enforced via `FAIL_ON_PROJECT_REPOS`). Continuous integration on GitHub Actions uses the same
wrapper, so local and CI builds are identical.

## Module map

| Module | Namespace | Purpose |
| --- | --- | --- |
| `:app` | `ir.menuchi` | Application shell: screens, navigation and wiring built on the core modules. |
| `:core:common` | `ir.menuchi.core.common` | Pure Kotlin utilities: Persian/ASCII digit conversion (`PersianDigits`), price formatting (`PriceFormatter`), slug generation (`Slugifier`), standalone HTML menu export (`HtmlMenuGenerator`), and JSON backup encode/decode (`BackupCodec`). |
| `:core:domain` | `ir.menuchi.core.domain` | Framework-free domain models (`Menu`, `Category`, `Product`, `Business`, `ThemeSettings`, `LayoutStyle`) and repository contracts (`MenuRepository`, `CategoryRepository`, `ProductRepository`, `BusinessRepository`, `ThemeRepository`). |
| `:core:database` | `ir.menuchi.core.database` | Room persistence: entities, DAOs, `MenuchiDatabase`, `DatabaseProvider`, plus `Room*Repository` implementations of the domain contracts. |
| `:core:designsystem` | `ir.menuchi.core.designsystem` | Material 3 theme (`MenuchiTheme`) with the deep-green brand palette, typography, 16 dp shapes, and shared composables (`MenuchiTopBar`, `EmptyState`, `ConfirmDialog`, `LoadingState`, `SectionHeader`, `MenuchiTextField`, `PriceText`, `StatusChip`). |

Dependency direction: `:app` → `:core:*` → `:core:domain`. The domain module has no Android
dependencies, so it can be reasoned about and tested without an emulator.

## Room schema history

`core/database` sets `exportSchema = true` and points the KSP `room.schemaLocation` at
`core/database/schemas/`. Every database version bump writes a new JSON schema file there; keep
those files committed so migrations can be written and validated. Version 1 is the initial schema
(menus, categories, products, business, theme_settings) and no migrations exist yet.

## Publishing backend

The Node/TypeScript publishing backend lives outside this directory at the repository root. The
Android app never requires it at runtime: publishing happens by exporting the generated HTML file
or a JSON backup produced by `:core:common`.
