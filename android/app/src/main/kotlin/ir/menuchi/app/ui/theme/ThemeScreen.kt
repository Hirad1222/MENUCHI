package ir.menuchi.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.VmFactory
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.designsystem.components.SectionHeader
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.ThemeSettings
import ir.menuchi.core.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val DEFAULT_PRIMARY_HEX = "#0E7C4A"
private const val DEFAULT_ACCENT_HEX = "#4CAF50"
private const val THEME_ROW_ID = 1L

/** Real hex color pairs (primary + accent) around deep green and teal hues. */
data class ColorPreset(val primaryHex: String, val accentHex: String)

private val COLOR_PRESETS = listOf(
    ColorPreset("#0E7C4A", "#4CAF50"),
    ColorPreset("#1B5E20", "#66BB6A"),
    ColorPreset("#14532D", "#4ADE80"),
    ColorPreset("#065F46", "#34D399"),
    ColorPreset("#064E3B", "#6EE7B7"),
    ColorPreset("#00695C", "#26A69A"),
    ColorPreset("#0F766E", "#2DD4BF"),
    ColorPreset("#115E59", "#5EEAD4"),
    ColorPreset("#134E4A", "#99F6E4"),
    ColorPreset("#047857", "#A7F3D0"),
)

data class ThemeFormState(
    val isLoading: Boolean = true,
    val primaryColorHex: String = DEFAULT_PRIMARY_HEX,
    val accentColorHex: String = DEFAULT_ACCENT_HEX,
    val layoutStyle: LayoutStyle = LayoutStyle.LIST,
    val showPrices: Boolean = true,
    val persianDigits: Boolean = false,
    val defaultLocale: String = "fa",
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val errorMessage: Int? = null,
)

class ThemeViewModel(private val themeRepository: ThemeRepository) : ViewModel() {

    private val _state = MutableStateFlow(ThemeFormState())
    val state: StateFlow<ThemeFormState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val theme = runCatching { themeRepository.getTheme() }.getOrNull() ?: defaultTheme()
            _state.update {
                it.copy(
                    isLoading = false,
                    primaryColorHex = theme.primaryColorHex,
                    accentColorHex = theme.accentColorHex,
                    layoutStyle = theme.layoutStyle,
                    showPrices = theme.showPrices,
                    persianDigits = theme.persianDigits,
                    defaultLocale = theme.defaultLocale,
                )
            }
        }
    }

    fun onPrimarySelected(hex: String) = _state.update { it.copy(primaryColorHex = hex) }

    fun onAccentSelected(hex: String) = _state.update { it.copy(accentColorHex = hex) }

    fun onLayoutStyleSelected(style: LayoutStyle) = _state.update { it.copy(layoutStyle = style) }

    fun onShowPricesChange(value: Boolean) = _state.update { it.copy(showPrices = value) }

    fun onPersianDigitsChange(value: Boolean) = _state.update { it.copy(persianDigits = value) }

    fun onDefaultLocaleChange(value: String) = _state.update { it.copy(defaultLocale = value) }

    fun consumeSaved() = _state.update { it.copy(saved = false) }

    suspend fun save() {
        val current = _state.value
        _state.update { it.copy(isSaving = true) }
        try {
            val existing = themeRepository.getTheme()
            themeRepository.saveTheme(
                ThemeSettings(
                    id = existing?.id ?: THEME_ROW_ID,
                    primaryColorHex = current.primaryColorHex,
                    accentColorHex = current.accentColorHex,
                    layoutStyle = current.layoutStyle,
                    showPrices = current.showPrices,
                    persianDigits = current.persianDigits,
                    defaultLocale = current.defaultLocale,
                ),
            )
            _state.update { it.copy(isSaving = false, saved = true) }
        } catch (throwable: Throwable) {
            _state.update { it.copy(isSaving = false, errorMessage = R.string.error_save_failed) }
        }
    }

    fun consumeError() = _state.update { it.copy(errorMessage = null) }

    private fun defaultTheme() = ThemeSettings(
        id = THEME_ROW_ID,
        primaryColorHex = DEFAULT_PRIMARY_HEX,
        accentColorHex = DEFAULT_ACCENT_HEX,
        layoutStyle = LayoutStyle.LIST,
        showPrices = true,
        persianDigits = false,
        defaultLocale = "fa",
    )
}

@Composable
fun ThemeScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: ThemeViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            snackbarHostState.showSnackbar(context.getString(R.string.theme_saved))
            viewModel.consumeSaved()
        }
    }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { res ->
            snackbarHostState.showSnackbar(context.getString(res))
            viewModel.consumeError()
        }
    }

    Scaffold(
        topBar = { MenuchiTopBar(title = stringResource(R.string.theme_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            else -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                SectionHeader(text = stringResource(R.string.theme_primary_color))
                PresetGrid(
                    selectedHex = state.primaryColorHex,
                    onSelect = viewModel::onPrimarySelected,
                )
                SectionHeader(text = stringResource(R.string.theme_accent_color))
                PresetGrid(
                    selectedHex = state.accentColorHex,
                    onSelect = viewModel::onAccentSelected,
                )
                SectionHeader(text = stringResource(R.string.theme_layout_style))
                LayoutStyleSelector(
                    selected = state.layoutStyle,
                    onSelect = viewModel::onLayoutStyleSelected,
                )
                SectionHeader(text = stringResource(R.string.theme_title))
                SwitchRow(
                    label = stringResource(R.string.theme_show_prices),
                    checked = state.showPrices,
                    onCheckedChange = viewModel::onShowPricesChange,
                )
                SwitchRow(
                    label = stringResource(R.string.theme_persian_digits),
                    checked = state.persianDigits,
                    onCheckedChange = viewModel::onPersianDigitsChange,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LocaleRadioGroup(
                    selected = state.defaultLocale,
                    onSelect = viewModel::onDefaultLocaleChange,
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = { scope.launch { viewModel.save() } },
                    enabled = !state.isSaving,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(52.dp),
                ) {
                    Text(
                        text = stringResource(R.string.action_save),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun PresetGrid(selectedHex: String, onSelect: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        COLOR_PRESETS.chunked(2).forEach { rowPresets ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                rowPresets.forEach { preset ->
                    PresetSwatch(
                        preset = preset,
                        isSelected = preset.primaryHex.equals(selectedHex, ignoreCase = true),
                        onSelect = { onSelect(preset.primaryHex) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (rowPresets.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PresetSwatch(
    preset: ColorPreset,
    isSelected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = parseHexColor(preset.primaryHex)
    val accent = parseHexColor(preset.accentHex)
    val borderModifier = if (isSelected) {
        Modifier.border(
            width = 3.dp,
            color = MaterialTheme.colorScheme.primary,
            shape = MaterialTheme.shapes.medium,
        )
    } else {
        Modifier
    }
    Column(
        modifier = modifier
            .then(borderModifier)
            .clickable(onClick = onSelect)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(primary, CircleShape),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accent, CircleShape),
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = preset.primaryHex,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun parseHexColor(hex: String): Color {
    return try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (exception: IllegalArgumentException) {
        Color(android.graphics.Color.parseColor(DEFAULT_PRIMARY_HEX))
    }
}

@Composable
private fun LayoutStyleSelector(selected: LayoutStyle, onSelect: (LayoutStyle) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LayoutStyleOption(
            style = LayoutStyle.LIST,
            label = stringResource(R.string.layout_list),
            icon = Icons.AutoMirrored.Filled.List,
            selected = selected == LayoutStyle.LIST,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
        )
        LayoutStyleOption(
            style = LayoutStyle.GRID,
            label = stringResource(R.string.layout_grid),
            icon = Icons.Filled.GridView,
            selected = selected == LayoutStyle.GRID,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
        )
        LayoutStyleOption(
            style = LayoutStyle.CARDS,
            label = stringResource(R.string.layout_cards),
            icon = Icons.Filled.ViewAgenda,
            selected = selected == LayoutStyle.CARDS,
            onSelect = onSelect,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun LayoutStyleOption(
    style: LayoutStyle,
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onSelect: (LayoutStyle) -> Unit,
    modifier: Modifier = Modifier,
) {
    FilterChip(
        selected = selected,
        onClick = { onSelect(style) },
        label = { Text(text = label) },
        leadingIcon = {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        },
        modifier = modifier,
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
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
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun LocaleRadioGroup(selected: String, onSelect: (String) -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text(
                text = stringResource(R.string.theme_default_locale),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            RadioRow(
                label = stringResource(R.string.language_persian),
                selected = selected == "fa",
                onSelect = { onSelect("fa") },
            )
            RadioRow(
                label = stringResource(R.string.language_english),
                selected = selected == "en",
                onSelect = { onSelect("en") },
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
