package ir.menuchi.app.ui.categories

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.ui.common.UiErrors
import ir.menuchi.core.designsystem.components.ConfirmDialog
import ir.menuchi.core.designsystem.components.EmptyState
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTextField
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CategoriesUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val menuName: String = "",
    val categories: List<Category> = emptyList(),
)
class CategoriesViewModel(
    savedStateHandle: SavedStateHandle,
    private val menuRepository: MenuRepository,
    private val categoryRepository: CategoryRepository,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L

    private val menuName = MutableStateFlow("")
    private val _error = MutableStateFlow<Int?>(null)

    /** One-shot user-facing error; consumed by the screen after showing it. */
    val error: StateFlow<Int?> = _error.asStateFlow()

    fun consumeError() {
        _error.value = null
    }

    val state: StateFlow<CategoriesUiState> = combine(
        categoryRepository.observeCategories(menuId)
            .map { categories -> categories.sortedBy { it.displayOrder } },
        menuName.asStateFlow(),
    ) { categories, menuNameValue ->
        CategoriesUiState(isLoading = false, menuName = menuNameValue, categories = categories)
    }
        .catch { emit(CategoriesUiState(isLoading = false, isError = true)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    init {
        viewModelScope.launch {
            runCatching { menuRepository.getMenu(menuId)?.name.orEmpty() }
                .onFailure { menuName.value = "" }
                .onSuccess { menuName.value = it }
        }
    }

    suspend fun addCategory(name: String, description: String): Boolean {
        if (name.isBlank()) return false
        val cleanName = name.trim()
        val existing = runCatching { categoryRepository.observeCategories(menuId).first() }.getOrNull()
        if (existing != null && existing.any { it.name.trim().equals(cleanName, ignoreCase = true) }) {
            _error.value = R.string.error_duplicate_name
            return false
        }
        return runCatching {
            val displayOrder = state.value.categories.size
            categoryRepository.createCategory(menuId, cleanName, description.trim(), displayOrder)
        }.onFailure { _error.value = UiErrors.resFor(it) }
            .isSuccess
    }

    suspend fun updateCategory(category: Category, name: String, description: String): Boolean {
        if (name.isBlank()) return false
        val cleanName = name.trim()
        val existing = runCatching { categoryRepository.observeCategories(menuId).first() }.getOrNull()
        if (existing != null && existing.any { it.id != category.id && it.name.trim().equals(cleanName, ignoreCase = true) }) {
            _error.value = R.string.error_duplicate_name
            return false
        }
        return runCatching {
            categoryRepository.updateCategory(
                category.copy(name = cleanName, description = description.trim()),
            )
        }.onFailure { _error.value = UiErrors.resFor(it) }
            .isSuccess
    }

    suspend fun deleteCategory(categoryId: Long) {
        runCatching { categoryRepository.deleteCategory(categoryId) }
            .onFailure { _error.value = R.string.error_delete_failed }
    }

    /** Moves the category one position up (towards the top of the menu). */
    suspend fun moveUp(category: Category) {
        move(category, -1)
    }

    /** Moves the category one position down (towards the bottom of the menu). */
    suspend fun moveDown(category: Category) {
        move(category, +1)
    }

    private suspend fun move(category: Category, offset: Int) {
        runCatching {
            val ordered = state.value.categories
            val index = ordered.indexOfFirst { it.id == category.id }
            val target = index + offset
            if (index < 0 || target !in ordered.indices) return
            val reordered = ordered.toMutableList().apply {
                removeAt(index)
                add(target, category)
            }
            categoryRepository.reorderCategories(reordered.map { it.id })
        }.onFailure { _error.value = R.string.error_save_failed }
    }

    companion object {
        const val KEY_MENU_ID = "menuId"
    }
}

@Composable
fun CategoriesScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: CategoriesViewModel = viewModel(factory = remember { VmFactory(container) })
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
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var deletingCategory by remember { mutableStateOf<Category?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            MenuchiTopBar(
                title = stringResource(R.string.categories_title),
                onBack = onBack,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
                text = { Text(text = stringResource(R.string.categories_empty_action)) },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            state.isError -> EmptyState(
                icon = Icons.Filled.Category,
                title = stringResource(R.string.error_generic),
                subtitle = "",
            )
            state.categories.isEmpty() -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
            ) {
                EmptyState(
                    icon = Icons.Filled.Category,
                    title = stringResource(R.string.categories_empty_title),
                    subtitle = stringResource(R.string.categories_empty_subtitle),
                    actionLabel = stringResource(R.string.categories_empty_action),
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
                item(key = "header") {
                    if (state.menuName.isNotBlank()) {
                        Text(
                            text = state.menuName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(state.categories, key = { _, category -> category.id }) { index, category ->
                    CategoryCard(
                        position = index + 1,
                        category = category,
                        canMoveUp = index > 0,
                        canMoveDown = index < state.categories.lastIndex,
                        onEdit = { editingCategory = category },
                        onDelete = { deletingCategory = category },
                        onMoveUp = { scope.launch { viewModel.moveUp(category) } },
                        onMoveDown = { scope.launch { viewModel.moveDown(category) } },
                    )
                }
                item { Spacer(modifier = Modifier.height(72.dp)) }
            }
        }
    }

    if (showCreateDialog) {
        CategoryDialog(
            title = stringResource(R.string.category_dialog_create_title),
            initialName = "",
            initialDescription = "",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, description ->
                scope.launch {
                    viewModel.addCategory(name, description)
                    showCreateDialog = false
                }
            },
        )
    }

    editingCategory?.let { category ->
        CategoryDialog(
            title = stringResource(R.string.category_dialog_edit_title),
            initialName = category.name,
            initialDescription = category.description,
            onDismiss = { editingCategory = null },
            onConfirm = { name, description ->
                scope.launch {
                    viewModel.updateCategory(category, name, description)
                    editingCategory = null
                }
            },
        )
    }

    deletingCategory?.let { category ->
        ConfirmDialog(
            title = stringResource(R.string.dialog_delete_category_title),
            text = stringResource(R.string.dialog_delete_category_text),
            confirmLabel = stringResource(R.string.action_delete),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = {
                scope.launch { viewModel.deleteCategory(category.id) }
                deletingCategory = null
            },
            onDismiss = { deletingCategory = null },
        )
    }
}

@Composable
private fun CategoryCard(
    position: Int,
    category: Category,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = position.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.padding(start = 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (category.description.isNotBlank()) {
                        Text(
                            text = category.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                IconButton(onClick = onMoveUp, enabled = canMoveUp) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(R.string.action_move_up),
                    )
                }
                IconButton(onClick = onMoveDown, enabled = canMoveDown) {
                    Icon(
                        imageVector = Icons.Filled.ArrowDownward,
                        contentDescription = stringResource(R.string.action_move_down),
                    )
                }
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
private fun CategoryDialog(
    title: String,
    initialName: String,
    initialDescription: String,
    onDismiss: () -> Unit,
    onConfirm: (name: String, description: String) -> Unit,
) {
    var name by remember(title, initialName) { mutableStateOf(initialName) }
    var description by remember(title, initialDescription) { mutableStateOf(initialDescription) }
    val nameError = name.isBlank()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuchiTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = stringResource(R.string.category_name_label),
                    isError = nameError,
                    supportingText = if (nameError) {
                        stringResource(R.string.category_error_name_required)
                    } else {
                        null
                    },
                )
                MenuchiTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.category_description_label),
                    singleLine = false,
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
