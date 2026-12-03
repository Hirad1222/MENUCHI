package ir.menuchi.app.ui.menus

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.ui.common.UiErrors
import ir.menuchi.app.ui.dashboard.NewMenuDialog
import ir.menuchi.app.util.TimeUtils
import ir.menuchi.core.designsystem.components.ConfirmDialog
import ir.menuchi.core.designsystem.components.EmptyState
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTextField
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.designsystem.components.StatusChip
import ir.menuchi.core.domain.model.Menu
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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MenuRow(val menu: Menu, val productCount: Int)

data class MenusUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val rows: List<MenuRow> = emptyList(),
    val persianDigits: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MenusViewModel(
    private val menuRepository: MenuRepository,
    private val productRepository: ProductRepository,
    settingsStore: SettingsStore,
) : ViewModel() {

    private val _error = MutableStateFlow<Int?>(null)

    /** One-shot user-facing error; consumed by the screen after showing it. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun consumeError() {
        _error.value = null
    }

    val state: StateFlow<MenusUiState> =
        menuRepository.observeMenus()
            .combine(settingsStore.preferences) { menus, prefs -> menus to prefs }
            .flatMapLatest { (menus, prefs) ->
                if (menus.isEmpty()) {
                    flowOf(MenusUiState(isLoading = false, rows = emptyList(), persianDigits = prefs.persianDigits))
                } else {
                    combine(
                        menus.map { menu ->
                            productRepository.observeProducts(menu.id, "").map { menu to it.size }
                        },
                    ) { pairs ->
                        MenusUiState(
                            isLoading = false,
                            rows = pairs.map { (menu, count) -> MenuRow(menu, count) },
                            persianDigits = prefs.persianDigits,
                        )
                    }
                }
            }
            .catch { emit(MenusUiState(isLoading = false, isError = true)) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MenusUiState())

    suspend fun createMenu(name: String, description: String): Boolean {
        if (name.isBlank()) return false
        return runCatching {
            menuRepository.createMenu(name.trim(), description.trim())
        }.onFailure { _error.value = UiErrors.resFor(it) }
            .isSuccess
    }

    suspend fun renameMenu(menu: Menu, name: String, description: String): Boolean {
        if (name.isBlank()) return false
        return runCatching {
            menuRepository.updateMenu(
                menu.copy(
                    name = name.trim(),
                    description = description.trim(),
                    updatedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }.onFailure { _error.value = UiErrors.resFor(it) }
            .isSuccess
    }

    suspend fun toggleActive(menu: Menu) {
        runCatching {
            menuRepository.updateMenu(
                menu.copy(
                    isActive = !menu.isActive,
                    updatedAtEpochMs = System.currentTimeMillis(),
                ),
            )
        }.onFailure { _error.value = R.string.error_save_failed }
    }

    suspend fun deleteMenu(menuId: Long) {
        runCatching { menuRepository.deleteMenu(menuId) }
            .onFailure { _error.value = R.string.error_delete_failed }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenusScreen(
    container: AppContainer,
    onOpenCategories: (Long) -> Unit,
    onOpenProducts: (Long) -> Unit,
    onOpenTheme: () -> Unit,
    onOpenPreview: (Long) -> Unit,
    onOpenExport: (Long) -> Unit,
    onOpenQr: (Long) -> Unit,
    onOpenApk: (Long) -> Unit,
) {
    val viewModel: MenusViewModel = viewModel(factory = remember { VmFactory(container) })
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

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingMenu by remember { mutableStateOf<Menu?>(null) }
    var deletingMenu by remember { mutableStateOf<Menu?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { MenuchiTopBar(title = stringResource(R.string.menus_title)) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
                text = { Text(text = stringResource(R.string.dashboard_new_menu)) },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            state.isError -> EmptyState(
                icon = Icons.Filled.MenuBook,
                title = stringResource(R.string.error_generic),
                subtitle = "",
            )
            state.rows.isEmpty() -> Column(modifier = Modifier.padding(padding)) {
                EmptyState(
                    icon = Icons.Filled.MenuBook,
                    title = stringResource(R.string.dashboard_empty_title),
                    subtitle = stringResource(R.string.dashboard_empty_subtitle),
                    actionLabel = stringResource(R.string.dashboard_empty_action),
                    onAction = { showCreateDialog = true },
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 12.dp),
            ) {
                items(state.rows, key = { it.menu.id }) { row ->
                    MenuCard(
                        row = row,
                        persianDigits = state.persianDigits,
                        onOpenCategories = { onOpenCategories(row.menu.id) },
                        onOpenProducts = { onOpenProducts(row.menu.id) },
                        onOpenTheme = onOpenTheme,
                        onOpenPreview = { onOpenPreview(row.menu.id) },
                        onOpenExport = { onOpenExport(row.menu.id) },
                        onOpenQr = { onOpenQr(row.menu.id) },
                        onOpenApk = { onOpenApk(row.menu.id) },
                        onEdit = { editingMenu = row.menu },
                        onDelete = { deletingMenu = row.menu },
                        onToggleActive = { scope.launch { viewModel.toggleActive(row.menu) } },
                    )
                }
                item { Spacer(modifier = Modifier.height(72.dp)) }
            }
        }
    }

    if (showCreateDialog) {
        NewMenuDialog(
            title = stringResource(R.string.menu_dialog_create_title),
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description ->
                scope.launch {
                    if (viewModel.createMenu(name, description)) {
                        showCreateDialog = false
                    }
                }
            },
        )
    }

    editingMenu?.let { menu ->
        EditMenuDialog(
            menu = menu,
            onDismiss = { editingMenu = null },
            onConfirm = { name, description ->
                scope.launch {
                    if (viewModel.renameMenu(menu, name, description)) {
                        editingMenu = null
                    }
                }
            },
        )
    }

    deletingMenu?.let { menu ->
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_menu_title),
            text = stringResource(R.string.dialog_delete_menu_text),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                scope.launch { viewModel.deleteMenu(menu.id) }
                deletingMenu = null
            },
            onDismiss = { deletingMenu = null },
        )
    }
}

@Composable
private fun MenuCard(
    row: MenuRow,
    persianDigits: Boolean,
    onOpenCategories: () -> Unit,
    onOpenProducts: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenPreview: () -> Unit,
    onOpenExport: () -> Unit,
    onOpenQr: () -> Unit,
    onOpenApk: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleActive: () -> Unit,
) {
    val menu = row.menu
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenProducts),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = menu.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                StatusChip(
                    text = stringResource(if (menu.isActive) R.string.menu_active else R.string.menu_inactive),
                    container = if (menu.isActive) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    content = if (menu.isActive) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Text(
                text = menu.slug,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.products_count_fmt, row.productCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(
                    R.string.created_date_fmt,
                    TimeUtils.formatEpochMs(
                        epochMs = menu.createdAtEpochMs,
                        localeTag = if (persianDigits) "fa" else "en",
                        persianDigits = persianDigits,
                    ),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onOpenProducts) {
                    Icon(
                        imageVector = Icons.Filled.Fastfood,
                        contentDescription = stringResource(R.string.menu_action_products),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onOpenCategories) {
                    Icon(
                        imageVector = Icons.Filled.Category,
                        contentDescription = stringResource(R.string.menu_action_categories),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onOpenTheme) {
                    Icon(
                        imageVector = Icons.Filled.Palette,
                        contentDescription = stringResource(R.string.menu_action_theme),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onOpenPreview) {
                    Icon(
                        imageVector = Icons.Filled.Visibility,
                        contentDescription = stringResource(R.string.menu_action_preview),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onOpenExport) {
                    Icon(
                        imageVector = Icons.Filled.PictureAsPdf,
                        contentDescription = stringResource(R.string.menu_action_export),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onOpenQr) {
                    Icon(
                        imageVector = Icons.Filled.QrCode2,
                        contentDescription = stringResource(R.string.menu_action_qr),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                IconButton(onClick = onOpenApk) {
                    Icon(
                        imageVector = Icons.Filled.Android,
                        contentDescription = stringResource(R.string.menu_action_apk),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onToggleActive) {
                    Icon(
                        imageVector = if (menu.isActive) Icons.Filled.Block else Icons.Filled.CheckCircle,
                        contentDescription = stringResource(
                            if (menu.isActive) R.string.menu_action_deactivate else R.string.menu_action_activate,
                        ),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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
private fun EditMenuDialog(menu: Menu, onDismiss: () -> Unit, onConfirm: (name: String, description: String) -> Unit) {
    var name by remember(menu.id) { mutableStateOf(menu.name) }
    var description by remember(menu.id) { mutableStateOf(menu.description) }
    val nameError = name.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.menu_dialog_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuchiTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.menu_name_label),
                    isError = nameError,
                    supportingText = if (nameError) stringResource(R.string.menu_error_name_required) else null,
                )
                MenuchiTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.menu_description_label),
                    singleLine = false,
                )
                Text(
                    text = "${stringResource(R.string.menu_slug_label)}: ${menu.slug}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name, description) }, enabled = !nameError) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
