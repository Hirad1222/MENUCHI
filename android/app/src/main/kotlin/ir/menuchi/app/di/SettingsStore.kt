package ir.menuchi.app.di

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

data class UiPreferences(
    val language: String,
    val persianDigits: Boolean,
    val currencyCode: String,
    val onboardingCompleted: Boolean,
)

private val Context.settingsDataStore by preferencesDataStore(name = "menuchi_settings")

class SettingsStore(private val context: Context) {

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

        fun default(): UiPreferences = UiPreferences(
            language = LANGUAGE_SYSTEM,
            persianDigits = false,
            currencyCode = DEFAULT_CURRENCY,
            onboardingCompleted = false,
        )
    }
}
