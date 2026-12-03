package ir.menuchi.app.ui.export

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.export.ExportManager
import ir.menuchi.app.util.ShareUtils
import ir.menuchi.core.designsystem.components.ConfirmDialog
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.domain.repository.MenuRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One-shot user-facing message: a string resource plus optional format args. */
data class UiMessage(val resId: Int, val args: List<Any> = emptyList())

data class ExportUiState(
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val menuName: String = "",
    val slug: String = "",
    val lastHtml: File? = null,
    val lastPdf: File? = null,
    val lastBackup: File? = null,
    val message: UiMessage? = null,
    val pendingRestore: Uri? = null,
)

class ExportViewModel(
    savedStateHandle: SavedStateHandle,
    private val exportManager: ExportManager,
    private val menuRepository: MenuRepository,
    private val settingsStore: SettingsStore,
    private val appContext: Context,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L

    private val _state = MutableStateFlow(ExportUiState())
    val state: StateFlow<ExportUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val menu = runCatching { menuRepository.getMenu(menuId) }.getOrNull()
            _state.update {
                it.copy(
                    isLoading = false,
                    menuName = menu?.name.orEmpty(),
                    slug = menu?.slug.orEmpty(),
                )
            }
        }
    }

    fun consumeMessage() = _state.update { it.copy(message = null) }

    suspend fun exportHtml(darkMode: Boolean) {
        val prefs = settingsStore.preferences.first()
        setBusy(true)
        try {
            val localeTag = if (prefs.language == SettingsStore.LANGUAGE_FA) "fa" else "en"
            val file = exportManager.exportHtml(
                menuId = menuId,
                localeTag = localeTag,
                darkMode = darkMode,
                persianDigits = prefs.persianDigits,
            )
            _state.update {
                it.copy(
                    lastHtml = file,
                    message = UiMessage(R.string.export_success_html, listOf(file.name)),
                )
            }
        } catch (throwable: Throwable) {
            _state.update { it.copy(message = UiMessage(R.string.export_error)) }
        } finally {
            setBusy(false)
        }
    }

    suspend fun exportPdf(pageLabelFormat: String, outOfStockLabel: String) {
        val prefs = settingsStore.preferences.first()
        setBusy(true)
        try {
            val localeTag = if (prefs.language == SettingsStore.LANGUAGE_FA) "fa" else "en"
            val file = exportManager.exportPdf(
                menuId = menuId,
                localeTag = localeTag,
                persianDigits = prefs.persianDigits,
                pageLabelFormat = pageLabelFormat,
                outOfStockLabel = outOfStockLabel,
            )
            _state.update {
                it.copy(
                    lastPdf = file,
                    message = UiMessage(R.string.export_success_pdf, listOf(file.name)),
                )
            }
        } catch (throwable: Throwable) {
            _state.update { it.copy(message = UiMessage(R.string.export_error)) }
        } finally {
            setBusy(false)
        }
    }

    suspend fun exportBackup() {
        setBusy(true)
        try {
            val file = exportManager.exportBackup()
            _state.update {
                it.copy(
                    lastBackup = file,
                    message = UiMessage(R.string.export_success_backup, listOf(file.name)),
                )
            }
        } catch (throwable: Throwable) {
            _state.update { it.copy(message = UiMessage(R.string.export_error)) }
        } finally {
            setBusy(false)
        }
    }

    fun saveLastHtmlTo(uri: Uri) = writeFileToMessage(_state.value.lastHtml, uri)

    fun saveLastPdfTo(uri: Uri) = writeFileToMessage(_state.value.lastPdf, uri)

    fun saveLastBackupTo(uri: Uri) = writeFileToMessage(_state.value.lastBackup, uri)

    fun requestRestore(uri: Uri) = _state.update { it.copy(pendingRestore = uri) }

    fun dismissRestore() = _state.update { it.copy(pendingRestore = null) }

    suspend fun confirmRestore() {
        val uri = _state.value.pendingRestore ?: return
        setBusy(true)
        try {
            val restoredMenus = exportManager.restoreBackup(uri)
            _state.update {
                it.copy(
                    pendingRestore = null,
                    message = UiMessage(R.string.restore_success_fmt, listOf(restoredMenus)),
                )
            }
        } catch (throwable: Throwable) {
            _state.update {
                it.copy(pendingRestore = null, message = UiMessage(R.string.export_error))
            }
        } finally {
            setBusy(false)
        }
    }

    private fun writeFileToMessage(file: File?, uri: Uri) {
        if (file == null) {
            _state.update { it.copy(message = UiMessage(R.string.export_error)) }
            return
        }
        viewModelScope.launch {
            setBusy(true)
            try {
                withContext(Dispatchers.IO) {
                    appContext.contentResolver.openOutputStream(uri)?.use { output ->
                        file.inputStream().use { input -> input.copyTo(output) }
                    } ?: error("Could not open output stream for $uri")
                }
                _state.update { it.copy(message = UiMessage(R.string.export_saved_to_device)) }
            } catch (throwable: Throwable) {
                _state.update { it.copy(message = UiMessage(R.string.export_error)) }
            } finally {
                setBusy(false)
            }
        }
    }

    private fun setBusy(busy: Boolean) = _state.update { it.copy(isBusy = busy) }

    companion object {
        const val KEY_MENU_ID = "menuId"
    }
}

@Composable
fun ExportScreen(container: AppContainer, onOpenQr: () -> Unit, onOpenApk: () -> Unit, onBack: () -> Unit) {
    val viewModel: ExportViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val darkMode = isSystemInDarkTheme()
    val snackbarHostState = remember { SnackbarHostState() }

    val htmlSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html"),
    ) { uri -> uri?.let(viewModel::saveLastHtmlTo) }
    val pdfSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri -> uri?.let(viewModel::saveLastPdfTo) }
    val backupSaveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri -> uri?.let(viewModel::saveLastBackupTo) }
    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> uri?.let(viewModel::requestRestore) }

    LaunchedEffect(state.message) {
        state.message?.let { message ->
            snackbarHostState.showSnackbar(
                context.getString(message.resId, *message.args.toTypedArray()),
            )
            viewModel.consumeMessage()
        }
    }

    Scaffold(
        topBar = { MenuchiTopBar(title = stringResource(R.string.export_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            else -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExportActionCard(
                    title = stringResource(R.string.export_html_title),
                    description = stringResource(R.string.export_html_desc),
                    runLabel = stringResource(R.string.export_run),
                    icon = { Icon(imageVector = Icons.Filled.Description, contentDescription = null) },
                    runEnabled = !state.isBusy,
                    onRun = { scope.launch { viewModel.exportHtml(darkMode = darkMode) } },
                    resultFile = state.lastHtml,
                    onShare = { file -> shareFile(context, file, "text/html") },
                    onSave = {
                        htmlSaveLauncher.launch(suggestedName(state.slug, "html"))
                    },
                )

                ExportActionCard(
                    title = stringResource(R.string.export_pdf_title),
                    description = stringResource(R.string.export_pdf_desc),
                    runLabel = stringResource(R.string.export_run),
                    icon = { Icon(imageVector = Icons.Filled.PictureAsPdf, contentDescription = null) },
                    runEnabled = !state.isBusy,
                    onRun = {
                        scope.launch {
                            viewModel.exportPdf(
                                pageLabelFormat = context.getString(R.string.pdf_page_fmt),
                                outOfStockLabel = context.getString(R.string.pdf_out_of_stock),
                            )
                        }
                    },
                    resultFile = state.lastPdf,
                    onShare = { file -> shareFile(context, file, "application/pdf") },
                    onSave = {
                        pdfSaveLauncher.launch(suggestedName(state.slug, "pdf"))
                    },
                )

                ExportActionCard(
                    title = stringResource(R.string.export_backup_title),
                    description = stringResource(R.string.export_backup_desc),
                    runLabel = stringResource(R.string.export_run),
                    icon = { Icon(imageVector = Icons.Filled.Backup, contentDescription = null) },
                    runEnabled = !state.isBusy,
                    onRun = { scope.launch { viewModel.exportBackup() } },
                    resultFile = state.lastBackup,
                    onShare = { file -> shareFile(context, file, "application/json") },
                    onSave = {
                        backupSaveLauncher.launch(suggestedName(state.slug, "json"))
                    },
                )

                RestoreCard(
                    enabled = !state.isBusy,
                    onPickFile = {
                        restoreLauncher.launch(arrayOf("application/json"))
                    },
                )

                OutlinedButton(
                    onClick = onOpenQr,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(imageVector = Icons.Filled.QrCode2, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 8.dp))
                    Text(text = stringResource(R.string.menu_action_qr))
                }

                OutlinedButton(
                    onClick = onOpenApk,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(imageVector = Icons.Filled.Android, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 8.dp))
                    Text(text = stringResource(R.string.menu_action_apk))
                }

                if (state.isBusy) {
                    Text(
                        text = stringResource(R.string.export_busy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }
        }
    }

    state.pendingRestore?.let {
        ConfirmDialog(
            title = stringResource(R.string.dialog_restore_title),
            text = stringResource(R.string.dialog_restore_text),
            confirmLabel = stringResource(R.string.action_ok),
            dismissLabel = stringResource(R.string.action_cancel),
            onConfirm = { scope.launch { viewModel.confirmRestore() } },
            onDismiss = viewModel::dismissRestore,
        )
    }
}

@Composable
private fun ExportActionCard(
    title: String,
    description: String,
    runLabel: String,
    icon: @Composable () -> Unit,
    runEnabled: Boolean,
    onRun: () -> Unit,
    resultFile: File?,
    onShare: (File) -> Unit,
    onSave: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                icon()
                Spacer(modifier = Modifier.padding(start = 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onRun, enabled = runEnabled) {
                    Text(text = runLabel)
                }
                Spacer(modifier = Modifier.weight(1f))
                if (resultFile != null) {
                    IconButton(onClick = { onShare(resultFile) }) {
                        Icon(
                            imageVector = Icons.Filled.Share,
                            contentDescription = stringResource(R.string.action_share_file),
                        )
                    }
                    IconButton(onClick = onSave) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = stringResource(R.string.action_save_to_device),
                        )
                    }
                }
            }
            if (resultFile != null) {
                Text(
                    text = resultFile.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun RestoreCard(enabled: Boolean, onPickFile: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(imageVector = Icons.Filled.Restore, contentDescription = null)
                Spacer(modifier = Modifier.padding(start = 12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.restore_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = stringResource(R.string.restore_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(onClick = onPickFile, enabled = enabled) {
                Text(text = stringResource(R.string.action_restore))
            }
        }
    }
}

private fun shareFile(context: Context, file: File, mimeType: String) {
    ShareUtils.shareFile(context, file, mimeType)
}

private fun suggestedName(slug: String, extension: String): String {
    val base = slug.ifBlank { "menuchi" }
    return "$base.$extension"
}
