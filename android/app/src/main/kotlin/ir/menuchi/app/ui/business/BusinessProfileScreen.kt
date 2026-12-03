package ir.menuchi.app.ui.business

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.ui.common.UiErrors
import ir.menuchi.app.util.CopyUtils
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTextField
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.repository.BusinessRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val LOGO_SUBFOLDER = "logos"

data class BusinessFormState(
    val isLoading: Boolean = true,
    val name: String = "",
    val description: String = "",
    val phone: String = "",
    val address: String = "",
    val openingHours: String = "",
    val instagram: String = "",
    val telegram: String = "",
    val website: String = "",
    val currencyCode: String = SettingsStore.DEFAULT_CURRENCY,
    val logoUri: String? = null,
    val nameError: Boolean = false,
    val isSaving: Boolean = false,
    val saved: Boolean = false,
    val errorMessage: Int? = null,
)

class BusinessViewModel(private val businessRepository: BusinessRepository) : ViewModel() {

    private val _state = MutableStateFlow(BusinessFormState())
    val state: StateFlow<BusinessFormState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val business = runCatching { businessRepository.getBusiness() }.getOrNull()
            _state.update { current ->
                current.copy(
                    isLoading = false,
                    name = business?.name.orEmpty(),
                    description = business?.description.orEmpty(),
                    phone = business?.phone.orEmpty(),
                    address = business?.address.orEmpty(),
                    openingHours = business?.openingHours.orEmpty(),
                    instagram = business?.instagram.orEmpty(),
                    telegram = business?.telegram.orEmpty(),
                    website = business?.website.orEmpty(),
                    currencyCode = business?.currencyCode?.takeIf { it.isNotBlank() }
                        ?: SettingsStore.DEFAULT_CURRENCY,
                    logoUri = business?.logoUri,
                )
            }
        }
    }

    fun onNameChange(value: String) = _state.update { it.copy(name = value, nameError = false) }

    fun onDescriptionChange(value: String) = _state.update { it.copy(description = value) }

    fun onPhoneChange(value: String) = _state.update { it.copy(phone = value) }

    fun onAddressChange(value: String) = _state.update { it.copy(address = value) }

    fun onOpeningHoursChange(value: String) = _state.update { it.copy(openingHours = value) }

    fun onInstagramChange(value: String) = _state.update { it.copy(instagram = value) }

    fun onTelegramChange(value: String) = _state.update { it.copy(telegram = value) }

    fun onWebsiteChange(value: String) = _state.update { it.copy(website = value) }

    fun onCurrencyChange(code: String) = _state.update { it.copy(currencyCode = code) }

    fun onLogoCopied(uri: String) = _state.update { it.copy(logoUri = uri) }

    fun onLogoRemoved() = _state.update { it.copy(logoUri = null) }

    fun consumeSaved() = _state.update { it.copy(saved = false) }

    fun save() {
        val current = _state.value
        if (current.name.isBlank()) {
            _state.update { it.copy(nameError = true) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(isSaving = true) }
            try {
                val existing = businessRepository.getBusiness()
                businessRepository.saveBusiness(
                    Business(
                        id = existing?.id ?: BUSINESS_ROW_ID,
                        name = current.name.trim(),
                        logoUri = current.logoUri,
                        description = current.description.trim(),
                        phone = current.phone.trim(),
                        address = current.address.trim(),
                        instagram = current.instagram.trim().ifEmpty { null },
                        telegram = current.telegram.trim().ifEmpty { null },
                        website = current.website.trim().ifEmpty { null },
                        openingHours = current.openingHours.trim(),
                        currencyCode = current.currencyCode,
                    ),
                )
                _state.update { it.copy(isSaving = false, saved = true) }
            } catch (throwable: Throwable) {
                _state.update { it.copy(isSaving = false, errorMessage = UiErrors.resFor(throwable)) }
            }
        }
    }

    fun consumeError() = _state.update { it.copy(errorMessage = null) }

    companion object {
        const val BUSINESS_ROW_ID = 1L
    }
}

@Composable
fun BusinessProfileScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: BusinessViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val pickLogo = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val file = withContext(Dispatchers.IO) {
                    CopyUtils.copyToAppFiles(context, uri, LOGO_SUBFOLDER)
                }
                file?.let { viewModel.onLogoCopied(Uri.fromFile(it).toString()) }
            }
        }
    }

    LaunchedEffect(state.saved) {
        if (state.saved) {
            snackbarHostState.showSnackbar(context.getString(R.string.business_saved))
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
        topBar = { MenuchiTopBar(title = stringResource(R.string.business_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            else -> BusinessForm(
                state = state,
                onNameChange = viewModel::onNameChange,
                onDescriptionChange = viewModel::onDescriptionChange,
                onPhoneChange = viewModel::onPhoneChange,
                onAddressChange = viewModel::onAddressChange,
                onOpeningHoursChange = viewModel::onOpeningHoursChange,
                onInstagramChange = viewModel::onInstagramChange,
                onTelegramChange = viewModel::onTelegramChange,
                onWebsiteChange = viewModel::onWebsiteChange,
                onCurrencyChange = viewModel::onCurrencyChange,
                onRemoveLogo = viewModel::onLogoRemoved,
                onPickLogo = {
                    pickLogo.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onSave = viewModel::save,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BusinessForm(
    state: BusinessFormState,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onPhoneChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onOpeningHoursChange: (String) -> Unit,
    onInstagramChange: (String) -> Unit,
    onTelegramChange: (String) -> Unit,
    onWebsiteChange: (String) -> Unit,
    onCurrencyChange: (String) -> Unit,
    onRemoveLogo: () -> Unit,
    onPickLogo: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LogoSection(
            logoUri = state.logoUri,
            onPickLogo = onPickLogo,
            onRemoveLogo = onRemoveLogo,
        )

        MenuchiTextField(
            value = state.name,
            onValueChange = onNameChange,
            label = stringResource(R.string.business_name_label),
            isError = state.nameError,
            supportingText = if (state.nameError) {
                stringResource(R.string.business_name_required)
            } else {
                null
            },
        )

        MenuchiTextField(
            value = state.description,
            onValueChange = onDescriptionChange,
            label = stringResource(R.string.business_description_label),
            singleLine = false,
        )

        MenuchiTextField(
            value = state.phone,
            onValueChange = onPhoneChange,
            label = stringResource(R.string.business_phone_label),
            keyboardType = KeyboardType.Phone,
        )

        MenuchiTextField(
            value = state.address,
            onValueChange = onAddressChange,
            label = stringResource(R.string.business_address_label),
            singleLine = false,
        )

        MenuchiTextField(
            value = state.openingHours,
            onValueChange = onOpeningHoursChange,
            label = stringResource(R.string.business_hours_label),
        )

        MenuchiTextField(
            value = state.instagram,
            onValueChange = onInstagramChange,
            label = stringResource(R.string.business_instagram_label),
        )

        MenuchiTextField(
            value = state.telegram,
            onValueChange = onTelegramChange,
            label = stringResource(R.string.business_telegram_label),
        )

        MenuchiTextField(
            value = state.website,
            onValueChange = onWebsiteChange,
            label = stringResource(R.string.business_website_label),
            keyboardType = KeyboardType.Uri,
        )

        CurrencyDropdown(selectedCode = state.currencyCode, onSelected = onCurrencyChange)

        Button(
            onClick = onSave,
            enabled = !state.isSaving,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(
                text = stringResource(R.string.action_save),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun LogoSection(logoUri: String?, onPickLogo: () -> Unit, onRemoveLogo: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(112.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onPickLogo),
            contentAlignment = Alignment.Center,
        ) {
            if (logoUri != null) {
                AsyncImage(
                    model = logoUri,
                    contentDescription = stringResource(R.string.business_logo_label),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.Image,
                    contentDescription = stringResource(R.string.action_pick_image),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        Text(
            text = stringResource(R.string.business_logo_label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onPickLogo) {
            Text(text = stringResource(R.string.action_pick_image))
        }
        if (logoUri != null) {
            OutlinedButton(onClick = onRemoveLogo) {
                Text(text = stringResource(R.string.action_remove))
            }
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
            label = { Text(text = stringResource(R.string.business_currency_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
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
private fun currencyLabel(code: String): String = stringResource(
    when (code) {
        "USD" -> R.string.currency_usd
        "EUR" -> R.string.currency_eur
        "AED" -> R.string.currency_aed
        "TRY" -> R.string.currency_try
        else -> R.string.currency_irr
    },
)
