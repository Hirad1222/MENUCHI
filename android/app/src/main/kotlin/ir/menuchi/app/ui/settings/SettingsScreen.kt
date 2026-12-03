package ir.menuchi.app.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.core.os.LocaleListCompat
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.di.UiPreferences
import ir.menuchi.app.di.VmFactory
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.designsystem.components.SectionHeader
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Applies the stored language preference to the app via AppCompat per-app locales.
 * Empty locale list means "follow the system language".
 */
fun applyAppLocale(language: String) {
    val target = when (language) {
        SettingsStore.LANGUAGE_FA -> LocaleListCompat.forLanguageTags("fa-IR")
        SettingsStore.LANGUAGE_EN -> LocaleListCompat.forLanguageTags("en")
        else -> LocaleListCompat.getEmptyLocaleList()
    }
    if (AppCompatDelegate.getApplicationLocales() != target) {
        AppCompatDelegate.setApplicationLocales(target)
    }
}

class SettingsViewModel(private val settingsStore: SettingsStore) : ViewModel() {

    val preferences: StateFlow<UiPreferences?> = settingsStore.preferences
        .map<UiPreferences, UiPreferences?> { it }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<Int?>(null)

    /** One-shot user-facing error; consumed by the screen after showing it. */ 
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun consumeError() {
        _error.value = null
    }

    fun onLanguageChange(language: String) {
        viewModelScope.launch {
            runCatching { settingsStore.setLanguage(language) }
                .onFailure { _error.value = R.string.error_save_failed }
        }
    }

    fun onPersianDigitsChange(enabled: Boolean) {
        viewModelScope.launch {
            runCatching { settingsStore.setPersianDigits(enabled) }
                .onFailure { _error.value = R.string.error_save_failed }
        }
    }

    fun onCurrencyChange(code: String) {
        viewModelScope.launch {
            runCatching { settingsStore.setCurrencyCode(code) }
                .onFailure { _error.value = R.string.error_save_failed }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, onOpenAbout: () -> Unit, onBack: () -> Unit) {
    val viewModel: SettingsViewModel = viewModel(factory = remember { VmFactory(container) })
    val prefs by viewModel.preferences.collectAsState()
    val errorRes by viewModel.error.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(errorRes) {
        errorRes?.let { res ->
            snackbarHostState.showSnackbar(context.getString(res))
            viewModel.consumeError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { MenuchiTopBar(title = stringResource(R.string.settings_title), onBack = onBack) },
    ) { padding ->
        val current = prefs
        when {
            current == null -> LoadingState()
            else -> SettingsContent(
                prefs = current,
                onLanguageChange = viewModel::onLanguageChange,
                onPersianDigitsChange = viewModel::onPersianDigitsChange,
                onCurrencyChange = viewModel::onCurrencyChange,
                onOpenAbout = onOpenAbout,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsContent(
    prefs: UiPreferences,
    onLanguageChange: (String) -> Unit,
    onPersianDigitsChange: (Boolean) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp),
    ) {
        SectionHeader(text = stringResource(R.string.settings_language))
        LanguageRadioGroup(selected = prefs.language, onSelect = onLanguageChange)

        SectionHeader(text = stringResource(R.string.settings_persian_digits))
        SwitchRow(
            label = stringResource(R.string.settings_persian_digits),
            description = stringResource(R.string.settings_persian_digits_desc),
            checked = prefs.persianDigits,
            onCheckedChange = onPersianDigitsChange,
        )

        SectionHeader(text = stringResource(R.string.settings_currency))
        CurrencyDropdown(selectedCode = prefs.currencyCode, onSelected = onCurrencyChange)

        SectionHeader(text = stringResource(R.string.settings_about))
        AboutRow(onClick = onOpenAbout)
    }
}

@Composable
private fun LanguageRadioGroup(selected: String, onSelect: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            RadioRow(
                label = stringResource(R.string.language_system),
                selected = selected == SettingsStore.LANGUAGE_SYSTEM,
                onSelect = { onSelect(SettingsStore.LANGUAGE_SYSTEM) },
            )
            RadioRow(
                label = stringResource(R.string.language_english),
                selected = selected == SettingsStore.LANGUAGE_EN,
                onSelect = { onSelect(SettingsStore.LANGUAGE_EN) },
            )
            RadioRow(
                label = stringResource(R.string.language_persian),
                selected = selected == SettingsStore.LANGUAGE_FA,
                onSelect = { onSelect(SettingsStore.LANGUAGE_FA) },
            )
        }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onSelect)
        Text(text = label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CurrencyDropdown(selectedCode: String, onSelected: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = currencyLabel(selectedCode),
            onValueChange = {},
            readOnly = true,
            label = { Text(text = stringResource(R.string.settings_currency)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            SettingsStore.CURRENCIES.forEach { code ->
                DropdownMenuItem(
                    text = { Text(text = currencyLabel(code)) },
                    onClick = {
                        onSelected(code)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun AboutRow(onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.padding(start = 12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.settings_about),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = stringResource(R.string.settings_about_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun currencyLabel(code: String): String = stringResource(
    when (code) {
        "USD" -> R.string.currency_usd
        "EUR" -> R.string.currency_eur
        "AED" -> R.string.currency_aed
        "TRY" -> R.string.currency_try
        else -> R.string.currency_irr
    },
)
