package ir.menuchi.app.ui.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.RestaurantMenu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.util.ShareUtils
import ir.menuchi.core.common.Slugifier
import ir.menuchi.core.designsystem.components.EmptyState
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.designsystem.components.StatusChip
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val business: Business? = null,
    val menus: List<Menu> = emptyList(),
    val menuCount: Int = 0,
    val categoryCount: Int = 0,
    val productCount: Int = 0,
) {
    val isBusinessComplete: Boolean
        get() = business != null && business.name.isNotBlank()
}

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(
    private val menuRepository: MenuRepository,
    private val categoryRepository: CategoryRepository,
    private val productRepository: ProductRepository,
    private val businessRepository: BusinessRepository,
) : ViewModel() {

    val state: StateFlow<DashboardUiState> = combine(
        menuRepository.observeMenus(),
        businessRepository.observeBusiness(),
        totalCategoryCount(),
        totalProductCount(),
    ) { menus, business, categoryCount, productCount ->
        DashboardUiState(
            isLoading = false,
            isError = false,
            business = business,
            menus = menus,
            menuCount = menus.size,
            categoryCount = categoryCount,
            productCount = productCount,
        )
    }
        .catch { emit(DashboardUiState(isLoading = false, isError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUiState())

    private fun totalCategoryCount() = menuRepository.observeMenus().flatMapLatest { menus ->
        if (menus.isEmpty()) {
            flowOf(0)
        } else {
            combine(menus.map { menu -> categoryRepository.observeCategories(menu.id).map { it.size } }) { sizes ->
                sizes.sum()
            }
        }
    }

    private fun totalProductCount() = menuRepository.observeMenus().flatMapLatest { menus ->
        if (menus.isEmpty()) {
            flowOf(0)
        } else {
            combine(menus.map { menu -> productRepository.observeProducts(menu.id, "").map { it.size } }) { sizes ->
                sizes.sum()
            }
        }
    }

    private val _error = MutableStateFlow<Int?>(null)

    /** One-shot user-facing error; consumed by the screen after showing it. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun consumeError() {
        _error.value = null
    }

    suspend fun createMenu(name: String, description: String): Boolean {
        if (name.isBlank()) return false
        return runCatching {
            menuRepository.createMenu(name.trim(), description.trim())
        }.onFailure { _error.value = R.string.error_save_failed }
            .isSuccess
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    container: AppContainer,
    onOpenBusiness: () -> Unit,
    onOpenMenus: () -> Unit,
    onOpenMenu: (Long) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val viewModel: DashboardViewModel = viewModel(factory = remember { VmFactory(container) })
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

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            MenuchiTopBar(
                title = stringResource(R.string.dashboard_title),
                actions = {
                    IconButton(onClick = onOpenAbout) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = stringResource(R.string.settings_about),
                        )
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = stringResource(R.string.settings_title),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.dashboard_new_menu),
                )
            }
        },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            state.isError -> EmptyState(
                icon = Icons.Filled.RestaurantMenu,
                title = stringResource(R.string.error_generic),
                subtitle = "",
                actionLabel = null,
                onAction = null,
            )
            else -> DashboardContent(
                state = state,
                onOpenBusiness = onOpenBusiness,
                onOpenMenus = onOpenMenus,
                onOpenMenu = onOpenMenu,
                onNewMenu = { showCreateDialog = true },
                modifier = Modifier.padding(padding),
            )
        }
    }

    if (showCreateDialog) {
        NewMenuDialog(
            title = stringResource(R.string.dashboard_new_menu),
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
}

@Composable
private fun DashboardContent(
    state: DashboardUiState,
    onOpenBusiness: () -> Unit,
    onOpenMenus: () -> Unit,
    onOpenMenu: (Long) -> Unit,
    onNewMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "business_card") {
            BusinessCompletionCard(
                isComplete = state.isBusinessComplete,
                businessName = state.business?.name.orEmpty(),
                onClick = onOpenBusiness,
            )
        }
        item(key = "stats") {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StatCard(
                    label = stringResource(R.string.stat_menus),
                    count = state.menuCount,
                    icon = Icons.Filled.MenuBook,
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    label = stringResource(R.string.stat_categories),
                    count = state.categoryCount,
                    icon = Icons.Filled.Category,
                    modifier = Modifier.weight(1f),
                )
                StatCard(
                    label = stringResource(R.string.stat_products),
                    count = state.productCount,
                    icon = Icons.Filled.Store,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (state.menus.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    icon = Icons.Filled.RestaurantMenu,
                    title = stringResource(R.string.dashboard_empty_title),
                    subtitle = stringResource(R.string.dashboard_empty_subtitle),
                    actionLabel = stringResource(R.string.dashboard_empty_action),
                    onAction = onNewMenu,
                )
            }
        } else {
            item(key = "menus_header") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.stat_menus),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onOpenMenus) {
                        Text(text = stringResource(R.string.menus_title))
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = stringResource(R.string.menus_title),
                        )
                    }
                }
            }
            items(state.menus, key = { it.id }) { menu ->
                MenuSummaryCard(menu = menu, onClick = { onOpenMenu(menu.id) })
            }
        }
        item(key = "pro_card") {
            ProInfoCard(onOpenGitHub = { ShareUtils.openUrl(context, ShareUtils.MENUCHI_GITHUB_URL) })
        }
        item(key = "footer") {
            Spacer(modifier = Modifier.height(88.dp))
        }
    }
}

@Composable
private fun BusinessCompletionCard(isComplete: Boolean, businessName: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isComplete) {
                MaterialTheme.colorScheme.surfaceVariant
            } else {
                MaterialTheme.colorScheme.primaryContainer
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Store,
                contentDescription = null,
                tint = if (isComplete) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onPrimaryContainer
                },
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.dashboard_business_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = if (isComplete) {
                        stringResource(R.string.dashboard_business_complete)
                    } else {
                        stringResource(R.string.dashboard_business_incomplete)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isComplete && businessName.isNotBlank()) {
                    Text(
                        text = businessName,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            TextButton(onClick = onClick) {
                Text(text = stringResource(R.string.dashboard_business_action))
            }
        }
    }
}

@Composable
private fun StatCard(label: String, count: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    ElevatedCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MenuSummaryCard(menu: Menu, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = menu.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = menu.slug,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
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
    }
}

@Composable
private fun ProInfoCard(onOpenGitHub: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = stringResource(R.string.pro_card_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.pro_card_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onOpenGitHub) {
                Icon(
                    imageVector = Icons.Filled.OpenInNew,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(R.string.pro_card_button))
            }
        }
    }
}

@Composable
fun NewMenuDialog(title: String, onDismiss: () -> Unit, onConfirm: (name: String, description: String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    val nameError = name.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(text = stringResource(R.string.menu_name_label)) },
                    isError = nameError,
                    supportingText = if (nameError) {
                        { Text(text = stringResource(R.string.menu_error_name_required)) }
                    } else {
                        null
                    },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = { Text(text = stringResource(R.string.menu_description_label)) },
                    singleLine = false,
                )
                Text(
                    text = "${stringResource(R.string.menu_slug_label)}: ${Slugifier.slugify(name)} — " +
                        stringResource(R.string.menu_slug_auto),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name, description) },
                enabled = !nameError,
            ) {
                Text(text = stringResource(R.string.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}
