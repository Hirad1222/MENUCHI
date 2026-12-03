package ir.menuchi.app.ui.qr

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.qr.QrGenerator
import ir.menuchi.app.qr.QrPayloadBuilder
import ir.menuchi.app.util.ShareUtils
import ir.menuchi.core.designsystem.components.EmptyState
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val QR_SIZE_PX = 1024

data class QrUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val bitmap: Bitmap? = null,
    val payload: String = "",
    val menuName: String = "",
)

class QrViewModel(
    savedStateHandle: SavedStateHandle,
    private val menuRepository: MenuRepository,
    private val categoryRepository: CategoryRepository,
    private val productRepository: ProductRepository,
    private val businessRepository: BusinessRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L

    private val _state = MutableStateFlow(QrUiState())
    val state: StateFlow<QrUiState> = _state.asStateFlow()

    init {
        load()
    }

    /** Builds the plain-text payload and encodes it into a QR bitmap off the main thread. */
    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, isError = false) }
            try {
                val menu = menuRepository.getMenu(menuId)
                    ?: error("Menu $menuId was not found")
                val business = businessRepository.getBusiness()
                val categories = categoryRepository.observeCategories(menuId).first()
                val products = productRepository.observeProducts(menuId, "").first()
                val prefs = settingsStore.preferences.first()
                val currencyCode = business?.currencyCode?.takeIf { it.isNotBlank() }
                    ?: prefs.currencyCode
                val payload = QrPayloadBuilder.build(
                    business = business,
                    menu = menu,
                    categories = categories,
                    products = products,
                    currencyCode = currencyCode,
                    persianDigits = prefs.persianDigits,
                )
                val bitmap = withContext(Dispatchers.Default) {
                    QrGenerator.generate(payload, QR_SIZE_PX)
                }
                if (bitmap == null) {
                    _state.update { it.copy(isLoading = false, isError = true) }
                } else {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isError = false,
                            bitmap = bitmap,
                            payload = payload,
                            menuName = menu.name,
                        )
                    }
                }
            } catch (throwable: Throwable) {
                _state.update { it.copy(isLoading = false, isError = true) }
            }
        }
    }

    companion object {
        const val KEY_MENU_ID = "menuId"
    }
}

@Composable
fun QrScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: QrViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingShareBitmap by remember { mutableStateOf(false) }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png"),
    ) { uri: Uri? ->
        uri?.let { target ->
            scope.launch {
                val displayName = writeBitmapTo(context, state.bitmap, target)
                snackbarHostState.showSnackbar(
                    if (displayName != null) {
                        context.getString(R.string.qr_saved_fmt, displayName)
                    } else {
                        context.getString(R.string.export_error)
                    },
                )
            }
        }
    }

    Scaffold(
        topBar = { MenuchiTopBar(title = stringResource(R.string.qr_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            state.isError -> EmptyState(
                icon = Icons.Filled.QrCode2,
                title = stringResource(R.string.qr_error),
                subtitle = "",
                actionLabel = stringResource(R.string.action_retry),
                onAction = viewModel::load,
            )
            else -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    state.bitmap?.let { bitmap ->
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.qr_title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                        )
                    }
                }

                Text(
                    text = state.menuName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Text(
                        text = state.payload,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 8,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.qr_pro_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            ShareUtils.openUrl(context, ShareUtils.MENUCHI_GITHUB_URL)
                        }) {
                            Icon(
                                imageVector = Icons.Filled.OpenInNew,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.padding(start = 8.dp))
                            Text(text = stringResource(R.string.pro_card_button))
                        }
                    }
                }

                Button(
                    onClick = { pendingShareBitmap = true },
                    enabled = state.bitmap != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(imageVector = Icons.Filled.Share, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 8.dp))
                    Text(text = stringResource(R.string.qr_share))
                }

                OutlinedButton(
                    onClick = { saveLauncher.launch("menuchi-qr.png") },
                    enabled = state.bitmap != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(imageVector = Icons.Filled.Save, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 8.dp))
                    Text(text = stringResource(R.string.qr_save))
                }
            }
        }
    }

    LaunchedShareEffect(
        request = pendingShareBitmap,
        bitmap = state.bitmap,
        context = context,
        onConsumed = { pendingShareBitmap = false },
    )
}

@Composable
private fun LaunchedShareEffect(
    request: Boolean,
    bitmap: Bitmap?,
    context: Context,
    onConsumed: () -> Unit,
) {
    LaunchedEffect(request) {
        if (request && bitmap != null) {
            val file = withContext(Dispatchers.IO) {
                writeBitmapToCache(context, bitmap)
            }
            ShareUtils.shareFile(context, file, "image/png")
            onConsumed()
        }
    }
}

/** Writes the bitmap to the SAF target and returns the chosen display name. */
private suspend fun writeBitmapTo(context: Context, bitmap: Bitmap?, target: Uri): String? {
    if (bitmap == null) return null
    return runCatching {
        val written = withContext(Dispatchers.IO) {
            context.contentResolver.openOutputStream(target)?.use { output ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
                true
            } ?: false
        }
        if (!written) {
            null
        } else {
            withContext(Dispatchers.IO) { queryDisplayName(context, target) }
        }
    }.getOrNull()
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    val fromCursor = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
    return fromCursor ?: uri.lastPathSegment
}

private fun writeBitmapToCache(context: Context, bitmap: Bitmap): File {
    val file = File(context.cacheDir, "menuchi-qr.png")
    FileOutputStream(file).use { stream ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
    }
    return file
}
