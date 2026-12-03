package ir.menuchi.app.ui.products

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.ui.common.UiErrors
import ir.menuchi.app.util.CopyUtils
import ir.menuchi.core.designsystem.components.ConfirmDialog
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTextField
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.ProductRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PRODUCT_IMAGE_SUBFOLDER = "products"

data class ProductEditorState(
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isEdit: Boolean = false,
    val name: String = "",
    val description: String = "",
    val priceInput: String = "",
    val categoryId: Long? = null,
    val imageUri: String? = null,
    val isAvailable: Boolean = true,
    val isFeatured: Boolean = false,
    val nameError: Boolean = false,
    val priceError: Boolean = false,
    val errorMessage: Int? = null,
)

class ProductEditorViewModel(
    savedStateHandle: SavedStateHandle,
    private val productRepository: ProductRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L
    private val productId: Long? = savedStateHandle.get<Long>(KEY_PRODUCT_ID)

    private val _state = MutableStateFlow(ProductEditorState(isEdit = productId != null))
    val state: StateFlow<ProductEditorState> = _state.asStateFlow()

    val categories: StateFlow<List<Category>> = categoryRepository.observeCategories(menuId)
        .map { list -> list.sortedBy { it.displayOrder } }
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            if (productId != null) {
                val product = runCatching { productRepository.getProduct(productId) }.getOrNull()
                _state.update { current ->
                    if (product == null) {
                        current.copy(isLoading = false, errorMessage = R.string.error_generic)
                    } else {
                        current.copy(
                            isLoading = false,
                            name = product.name,
                            description = product.description,
                            priceInput = product.price?.let { formatPriceInput(it) }.orEmpty(),
                            categoryId = product.categoryId,
                            imageUri = product.imageUri,
                            isAvailable = product.isAvailable,
                            isFeatured = product.isFeatured,
                        )
                    }
                }
            } else {
                _state.update { it.copy(isLoading = false) }
            }
        }
    }

    fun onNameChange(value: String) = _state.update { it.copy(name = value, nameError = false) }

    fun onDescriptionChange(value: String) = _state.update { it.copy(description = value) }

    fun onPriceChange(value: String) = _state.update { it.copy(priceInput = value, priceError = false) }

    fun onCategoryChange(categoryId: Long?) = _state.update { it.copy(categoryId = categoryId) }

    fun onImageCopied(uri: String) = _state.update { it.copy(imageUri = uri) }

    fun onImageRemoved() = _state.update { it.copy(imageUri = null) }

    fun onAvailabilityChange(available: Boolean) = _state.update { it.copy(isAvailable = available) }

    fun onFeaturedChange(featured: Boolean) = _state.update { it.copy(isFeatured = featured) }

    /** Returns true when the product was persisted successfully. */
    suspend fun save(): Boolean {
        val current = _state.value
        val name = current.name.trim()
        val price = parsedPrice()
        var valid = true
        if (name.isBlank()) valid = false
        if (current.priceInput.isNotBlank() && price == null) valid = false
        if (!valid) {
            _state.update {
                it.copy(nameError = name.isBlank(), priceError = price == null && current.priceInput.isNotBlank())
            }
            return false
        }
        _state.update { it.copy(isSaving = true) }
        return try {
            val now = System.currentTimeMillis()
            if (productId == null) {
                val displayOrder = productRepository.observeProducts(menuId, "")
                    .first()
                    .maxOfOrNull { it.displayOrder }?.plus(1) ?: 0
                productRepository.createProduct(
                    Product(
                        id = 0L,
                        menuId = menuId,
                        categoryId = current.categoryId,
                        name = name,
                        description = current.description.trim(),
                        price = price,
                        imageUri = current.imageUri,
                        isAvailable = current.isAvailable,
                        isFeatured = current.isFeatured,
                        displayOrder = displayOrder,
                        createdAtEpochMs = now,
                        updatedAtEpochMs = now,
                    ),
                )
            } else {
                val existing = productRepository.getProduct(productId) ?: return false
                productRepository.updateProduct(
                    existing.copy(
                        categoryId = current.categoryId,
                        name = name,
                        description = current.description.trim(),
                        price = price,
                        imageUri = current.imageUri,
                        isAvailable = current.isAvailable,
                        isFeatured = current.isFeatured,
                        updatedAtEpochMs = now,
                    ),
                )
            }
            true
        } catch (throwable: Throwable) {
            _state.update { it.copy(errorMessage = UiErrors.resFor(throwable)) }
            false
        } finally {
            _state.update { it.copy(isSaving = false) }
        }
    }

    suspend fun delete(): Boolean {
        val id = productId ?: return false
        return try {
            productRepository.deleteProduct(id)
            true
        } catch (throwable: Throwable) {
            _state.update { it.copy(errorMessage = R.string.error_delete_failed) }
            false
        }
    }

    fun consumeError() = _state.update { it.copy(errorMessage = null) }

    /** Empty input means "no price"; otherwise the input must be a non-negative number. */
    private fun parsedPrice(): Double? {
        val input = _state.value.priceInput.trim()
        if (input.isEmpty()) return null
        val value = input.toDoubleOrNull() ?: return null
        return if (value >= 0.0) value else null
    }

    private fun formatPriceInput(price: Double): String {
        return if (price == price.toLong().toDouble()) {
            price.toLong().toString()
        } else {
            price.toString()
        }
    }

    companion object {
        const val KEY_MENU_ID = "menuId"
        const val KEY_PRODUCT_ID = "productId"
    }
}

@Composable
fun ProductEditorScreen(container: AppContainer, onDone: () -> Unit) {
    val viewModel: ProductEditorViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.errorMessage) {
        state.errorMessage?.let { res ->
            snackbarHostState.showSnackbar(context.getString(res))
            viewModel.consumeError()
        }
    }

    var showDeleteConfirm by remember { mutableStateOf(false) }

    val pickImage = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val file = withContext(Dispatchers.IO) {
                    CopyUtils.copyToAppFiles(context, uri, PRODUCT_IMAGE_SUBFOLDER)
                }
                file?.let { viewModel.onImageCopied(Uri.fromFile(it).toString()) }
            }
        }
    }

    Scaffold(
        topBar = {
            MenuchiTopBar(
                title = stringResource(
                    if (state.isEdit) R.string.product_editor_edit_title else R.string.product_editor_new_title,
                ),
                onBack = onDone,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            else -> ProductEditorForm(
                state = state,
                categories = categories,
                onNameChange = viewModel::onNameChange,
                onDescriptionChange = viewModel::onDescriptionChange,
                onPriceChange = viewModel::onPriceChange,
                onCategoryChange = viewModel::onCategoryChange,
                onAvailabilityChange = viewModel::onAvailabilityChange,
                onFeaturedChange = viewModel::onFeaturedChange,
                onImageRemoved = viewModel::onImageRemoved,
                onPickImage = {
                    pickImage.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                onSave = {
                    scope.launch {
                        if (viewModel.save()) onDone()
                    }
                },
                onDeleteRequest = { showDeleteConfirm = true },
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            )
        }
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_product_title),
            text = stringResource(R.string.dialog_delete_product_text),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                showDeleteConfirm = false
                scope.launch {
                    if (viewModel.delete()) onDone()
                }
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductEditorForm(
    state: ProductEditorState,
    categories: List<Category>,
    onNameChange: (String) -> Unit,
    onDescriptionChange: (String) -> Unit,
    onPriceChange: (String) -> Unit,
    onCategoryChange: (Long?) -> Unit,
    onAvailabilityChange: (Boolean) -> Unit,
    onFeaturedChange: (Boolean) -> Unit,
    onImageRemoved: () -> Unit,
    onPickImage: () -> Unit,
    onSave: () -> Unit,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ImageSection(
            imageUri = state.imageUri,
            onPickImage = onPickImage,
            onImageRemoved = onImageRemoved,
        )

        MenuchiTextField(
            value = state.name,
            onValueChange = onNameChange,
            label = stringResource(R.string.product_name_label),
            isError = state.nameError,
            supportingText = if (state.nameError) {
                stringResource(R.string.product_error_name_required)
            } else {
                null
            },
        )

        MenuchiTextField(
            value = state.description,
            onValueChange = onDescriptionChange,
            label = stringResource(R.string.product_description_label),
            singleLine = false,
        )

        MenuchiTextField(
            value = state.priceInput,
            onValueChange = onPriceChange,
            label = stringResource(R.string.product_price_label),
            keyboardType = KeyboardType.Decimal,
            isError = state.priceError,
            supportingText = if (state.priceError) {
                stringResource(R.string.product_price_error)
            } else {
                stringResource(R.string.product_price_optional)
            },
        )

        CategoryDropdown(
            categories = categories,
            selectedCategoryId = state.categoryId,
            onSelected = onCategoryChange,
        )

        EditorSwitchRow(
            label = stringResource(R.string.product_featured_switch),
            checked = state.isFeatured,
            onCheckedChange = onFeaturedChange,
        )

        EditorSwitchRow(
            label = stringResource(R.string.product_available_switch),
            checked = state.isAvailable,
            onCheckedChange = onAvailabilityChange,
        )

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

        if (state.isEdit) {
            OutlinedButton(
                onClick = onDeleteRequest,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(
                    text = stringResource(R.string.action_delete),
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun ImageSection(imageUri: String?, onPickImage: () -> Unit, onImageRemoved: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(148.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onPickImage),
            contentAlignment = Alignment.Center,
        ) {
            if (imageUri != null) {
                AsyncImage(
                    model = imageUri,
                    contentDescription = stringResource(R.string.product_image_label),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                IconButton(
                    onClick = onImageRemoved,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.action_remove),
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Filled.Image,
                    contentDescription = stringResource(R.string.action_pick_image),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(44.dp),
                )
            }
        }
        OutlinedButton(onClick = onPickImage) {
            Text(text = stringResource(R.string.action_pick_image))
        }
    }
}

@Composable
private fun EditorSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDropdown(
    categories: List<Category>,
    selectedCategoryId: Long?,
    onSelected: (Long?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedName = categories.firstOrNull { it.id == selectedCategoryId }?.name
        ?: stringResource(R.string.category_none)
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it },
    ) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            label = { Text(text = stringResource(R.string.product_category_label)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor()
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuItem(
                text = { Text(text = stringResource(R.string.category_none)) },
                onClick = {
                    onSelected(null)
                    expanded = false
                },
            )
            categories.forEach { category ->
                DropdownMenuItem(
                    text = { Text(text = category.name) },
                    onClick = {
                        onSelected(category.id)
                        expanded = false
                    },
                )
            }
        }
    }
}
