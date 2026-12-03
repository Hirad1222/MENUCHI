package ir.menuchi.app.ui.products

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.ui.common.UiErrors
import ir.menuchi.core.designsystem.components.ConfirmDialog
import ir.menuchi.core.designsystem.components.EmptyState
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.designsystem.components.PriceText
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProductsUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val menuName: String = "",
    val query: String = "",
    val products: List<Product> = emptyList(),
    val persianDigits: Boolean = false,
    val currencyCode: String = SettingsStore.DEFAULT_CURRENCY,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ProductsViewModel(
    savedStateHandle: SavedStateHandle,
    private val menuRepository: MenuRepository,
    private val productRepository: ProductRepository,
    settingsStore: SettingsStore,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L

    private val _error = MutableStateFlow<Int?>(null)

    /** One-shot user-facing error; consumed by the screen after showing it. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun consumeError() {
        _error.value = null
    }

    private val query = MutableStateFlow("")
    private val menuName = MutableStateFlow("")

    val state: StateFlow<ProductsUiState> = combine(query, settingsStore.preferences, menuName) { q, prefs, name ->
        Triple(q, prefs, name)
    }
        .flatMapLatest { (q, prefs, name) ->
            productRepository.observeProducts(menuId, q.trim())
                .map { products ->
                    ProductsUiState(
                        isLoading = false,
                        menuName = name,
                        query = q,
                        products = products,
                        persianDigits = prefs.persianDigits,
                        currencyCode = prefs.currencyCode,
                    )
                }
        }
        .catch { emit(ProductsUiState(isLoading = false, isError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProductsUiState())

    init {
        viewModelScope.launch {
            runCatching { menuRepository.getMenu(menuId)?.name.orEmpty() }
                .onSuccess { menuName.value = it }
                .onFailure { menuName.value = "" }
        }
    }

    fun onQueryChange(value: String) {
        query.value = value
    }

    fun setAvailability(productId: Long, available: Boolean) {
        viewModelScope.launch {
            runCatching { productRepository.setAvailability(productId, available) }
                .onFailure { _error.value = R.string.error_save_failed }
        }
    }

    fun toggleFeatured(product: Product) {
        viewModelScope.launch {
            runCatching {
                productRepository.updateProduct(
                    product.copy(
                        isFeatured = !product.isFeatured,
                        updatedAtEpochMs = System.currentTimeMillis(),
                    ),
                )
            }.onFailure { _error.value = R.string.error_save_failed }
        }
    }

    fun deleteProduct(productId: Long) {
        viewModelScope.launch {
            runCatching { productRepository.deleteProduct(productId) }
                .onFailure { _error.value = R.string.error_delete_failed }
        }
    }

    companion object {
        const val KEY_MENU_ID = "menuId"
    }
}

@Composable
fun ProductsScreen(
    container: AppContainer,
    onAddProduct: () -> Unit,
    onEditProduct: (Long) -> Unit,
) {
    val viewModel: ProductsViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val errorRes by viewModel.error.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(errorRes) {
        errorRes?.let { res ->
            snackbarHostState.showSnackbar(context.getString(res))
            viewModel.consumeError()
        }
    }

    var deletingProduct by remember { mutableStateOf<Product?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { MenuchiTopBar(title = stringResource(R.string.products_title)) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddProduct,
                icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
                text = { Text(text = stringResource(R.string.products_empty_action)) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            OutlinedTextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                label = { Text(text = stringResource(R.string.products_search_label)) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                            )
                        }
                    }
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            when {
                state.isLoading -> LoadingState()
                state.isError -> EmptyState(
                    icon = Icons.Filled.Fastfood,
                    title = stringResource(R.string.error_generic),
                    subtitle = "",
                )
                state.products.isEmpty() && state.query.isBlank() -> EmptyState(
                    icon = Icons.Filled.Fastfood,
                    title = stringResource(R.string.products_empty_title),
                    subtitle = stringResource(R.string.products_empty_subtitle),
                    actionLabel = stringResource(R.string.products_empty_action),
                    onAction = onAddProduct,
                )
                state.products.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Search,
                    title = stringResource(R.string.products_no_results_title),
                    subtitle = stringResource(R.string.products_no_results_subtitle),
                )
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp, top = 4.dp),
                ) {
                    items(state.products, key = { it.id }) { product ->
                        ProductCard(
                            product = product,
                            persianDigits = state.persianDigits,
                            currencyCode = state.currencyCode,
                            onEdit = { onEditProduct(product.id) },
                            onDelete = { deletingProduct = product },
                            onToggleFeatured = { viewModel.toggleFeatured(product) },
                            onAvailabilityChange = { available ->
                                viewModel.setAvailability(product.id, available)
                            },
                        )
                    }
                }
            }
        }
    }

    deletingProduct?.let { product ->
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_product_title),
            text = stringResource(R.string.dialog_delete_product_text),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                viewModel.deleteProduct(product.id)
                deletingProduct = null
            },
            onDismiss = { deletingProduct = null },
        )
    }
}

@Composable
private fun ProductCard(
    product: Product,
    persianDigits: Boolean,
    currencyCode: String,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleFeatured: () -> Unit,
    onAvailabilityChange: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ProductThumbnail(product = product)
                Spacer(modifier = Modifier.padding(start = 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = product.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (product.description.isNotBlank()) {
                        Text(
                            text = product.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    PriceText(
                        amount = product.price,
                        currencyCode = currencyCode,
                        persianDigits = persianDigits,
                    )
                }
                IconButton(onClick = onToggleFeatured) {
                    Icon(
                        imageVector = if (product.isFeatured) Icons.Filled.Star else Icons.Outlined.Star,
                        contentDescription = stringResource(R.string.product_featured_label),
                        tint = if (product.isFeatured) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(R.string.product_available_label),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Switch(
                        checked = product.isAvailable,
                        onCheckedChange = onAvailabilityChange,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = stringResource(R.string.action_edit),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProductThumbnail(product: Product) {
    if (product.imageUri != null) {
        AsyncImage(
            model = product.imageUri,
            contentDescription = product.name,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(12.dp)),
        )
    } else {
        Column(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(12.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(64.dp),
            )
        }
    }
}
