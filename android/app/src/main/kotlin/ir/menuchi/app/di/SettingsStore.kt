package ir.menuchi.app.di

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import ir.menuchi.app.apkbuild.ApkBuildStore
import kotlinx.coroutines.flow.map
import java.io.IOException

data class UiPreferences(
    val language: String,
    val persianDigits: Boolean,
    val currencyCode: String,
    val onboardingCompleted: Boolean,
)

/** Last APK build so progress survives process death; never leaves the device. */
data class ApkBuildPrefs(
    val serverUrl: String,
    val buildId: String,
    val accessToken: String,
    val appName: String,
)

private val Context.settingsDataStore by preferencesDataStore(name = "menuchi_settings")

class SettingsStore(private val context: Context) : ApkBuildStore {

    val preferences: Flow<UiPreferences> = context.settingsDataStore.data
        .catch { throwable ->
            if (throwable is IOException) emit(emptyPreferences()) else throw throwable
        }
        .map { prefs ->
            UiPreferences(
                language = prefs[KEY_LANGUAGE] ?: LANGUAGE_SYSTEM,
                persianDigits = prefs[KEY_PERSIAN_DIGITS] ?: false,
                currencyCode = prefs[KEY_CURRENCY] ?: DEFAULT_CURRENCY,
                onboardingCompleted = prefs[KEY_ONBOARDING_COMPLETED] ?: false,
            )
        }

    suspend fun setLanguage(language: String) {
        context.settingsDataStore.edit { it[KEY_LANGUAGE] = language }
    }

    suspend fun setPersianDigits(enabled: Boolean) {
        context.settingsDataStore.edit { it[KEY_PERSIAN_DIGITS] = enabled }
    }

    suspend fun setCurrencyCode(code: String) {
        context.settingsDataStore.edit { it[KEY_CURRENCY] = code }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.settingsDataStore.edit { it[KEY_ONBOARDING_COMPLETED] = completed }
    }

    suspend fun setApkServerUrl(url: String) {
        context.settingsDataStore.edit { it[KEY_APK_SERVER_URL] = url.trim() }
    }

    suspend fun setLastApkBuild(build: ApkBuildPrefs?) {
        context.settingsDataStore.edit { prefs ->
            if (build == null) {
                prefs.remove(KEY_APK_BUILD_ID)
                prefs.remove(KEY_APK_BUILD_TOKEN)
                prefs.remove(KEY_APK_BUILD_APP_NAME)
            } else {
                prefs[KEY_APK_BUILD_ID] = build.buildId
                prefs[KEY_APK_BUILD_TOKEN] = build.accessToken
                prefs[KEY_APK_BUILD_APP_NAME] = build.appName
            }
        }
    }

    // ---- ApkBuildStore ----

    override suspend fun lastBuild(): ApkBuildPrefs? = lastApkBuild()

    override suspend fun saveBuild(build: ApkBuildPrefs) {
        setApkServerUrl(build.serverUrl)
        setLastApkBuild(build)
    }

    override suspend fun clearBuild() {
        setLastApkBuild(null)
    }

    /** Returns the last build (server url is stored separately) or null. */
    suspend fun lastApkBuild(): ApkBuildPrefs? {
        val prefs = context.settingsDataStore.data.first()
        val buildId = prefs[KEY_APK_BUILD_ID] ?: return null
        val token = prefs[KEY_APK_BUILD_TOKEN] ?: return null
        return ApkBuildPrefs(
            serverUrl = prefs[KEY_APK_SERVER_URL].orEmpty(),
            buildId = buildId,
            accessToken = token,
            appName = prefs[KEY_APK_BUILD_APP_NAME].orEmpty(),
        )
    }

    companion object {
        const val LANGUAGE_SYSTEM = "system"
        const val LANGUAGE_FA = "fa"
        const val LANGUAGE_EN = "en"
        const val DEFAULT_CURRENCY = "IRR"
        val CURRENCIES = listOf("IRR", "USD", "EUR", "AED", "TRY")

        private val KEY_LANGUAGE = stringPreferencesKey("language")
        private val KEY_PERSIAN_DIGITS = booleanPreferencesKey("persian_digits")
        private val KEY_CURRENCY = stringPreferencesKey("currency_code")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")

        private val KEY_APK_SERVER_URL = stringPreferencesKey("apk_server_url")
        private val KEY_APK_BUILD_ID = stringPreferencesKey("apk_build_id")
        private val KEY_APK_BUILD_TOKEN = stringPreferencesKey("apk_build_token")
        private val KEY_APK_BUILD_APP_NAME = stringPreferencesKey("apk_build_app_name")

        fun default(): UiPreferences = UiPreferences(
            language = LANGUAGE_SYSTEM,
            persianDigits = false,
            currencyCode = DEFAULT_CURRENCY,
            onboardingCompleted = false,
        )
    }
}
