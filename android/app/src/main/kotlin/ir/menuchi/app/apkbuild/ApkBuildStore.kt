package ir.menuchi.app.apkbuild

import ir.menuchi.app.di.ApkBuildPrefs

/**
 * Local persistence for APK build progress. Implemented by SettingsStore with
 * DataStore; faked in unit tests. The saved build lets the builder screen
 * re-attach to a running build after process death (no lost progress).
 */
interface ApkBuildStore {

    /** Last build (server url + id + token) or null. */
    suspend fun lastBuild(): ApkBuildPrefs?

    /** Persists the build AND the server url it belongs to. */
    suspend fun saveBuild(build: ApkBuildPrefs)

    /** Forgets the last build (user starts a fresh one). */
    suspend fun clearBuild()
}
