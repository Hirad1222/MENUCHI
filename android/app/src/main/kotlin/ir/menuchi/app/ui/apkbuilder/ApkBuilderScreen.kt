package ir.menuchi.app.ui.apkbuilder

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import ir.menuchi.app.R
import ir.menuchi.app.apkbuild.ApkBuildUiState
import ir.menuchi.app.apkbuild.ApkBuildViewModel
import ir.menuchi.app.apkbuild.Phase
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.VmFactory
import ir.menuchi.app.util.ImageEmbedder
import ir.menuchi.app.util.ShareUtils
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * APK Builder screen: turns the selected menu into a standalone, installable
 * Android app through the user's MENUCHI build server. Free for everyone.
 */
@Composable
fun ApkBuilderScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: ApkBuildViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    // Messages: single snackbar channel for validation + server errors.
    LaunchedEffect(state.messageRes) {
        state.messageRes?.let { res ->
            val detail = state.messageDetail
            val text = if (detail != null && (res == R.string.apk_error_server || res == R.string.apk_failed_title)) {
                context.getString(res) + "\n$detail"
            } else {
                context.getString(res)
            }
            snackbarHostState.showSnackbar(text)
            viewModel.dismissMessage()
        }
    }

    val pickIcon = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val dataUri = withContext(Dispatchers.IO) {
                    ImageEmbedder.embed(context, uri.toString())
                }
                viewModel.onIconPicked(dataUri)
            }
        }
    }

    Scaffold(
        topBar = { MenuchiTopBar(title = stringResource(R.string.apk_title), onBack = onBack) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when {
            state.phase == Phase.EDITING || state.phase == Phase.FAILED -> BuilderForm(
                state = state,
                onServerUrlChange = viewModel::onServerUrlChange,
                onAppNameChange = viewModel::onAppNameChange,
                onIconPicked = {
                    pickIcon.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onIconRemoved = { viewModel.onIconPicked(null) },
                onBuild = { viewModel.startBuild() },
                onReset = viewModel::resetBuild,
                modifier = Modifier.padding(padding),
            )

            else -> BuildProgress(
                state = state,
                onDownload = {
                    val url = viewModel.downloadUrl()
                    if (url != null) {
                        ShareUtils.openUrl(context, url)
                    } else {
                        scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.export_error)) }
                    }
                },
                onReset = viewModel::resetBuild,
                modifier = Modifier.padding(padding),
            )
        }
    }
}

@Composable
private fun BuilderForm(
    state: ApkBuildUiState,
    onServerUrlChange: (String) -> Unit,
    onAppNameChange: (String) -> Unit,
    onIconPicked: () -> Unit,
    onIconRemoved: () -> Unit,
    onBuild: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(imageVector = Icons.Filled.Android, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 12.dp))
                    Text(
                        text = stringResource(R.string.apk_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        OutlinedTextField(
            value = state.serverUrl,
            onValueChange = onServerUrlChange,
            label = { Text(text = stringResource(R.string.apk_server_url_label)) },
            supportingText = { Text(text = stringResource(R.string.apk_server_url_help)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = state.appName,
            onValueChange = onAppNameChange,
            label = { Text(text = stringResource(R.string.apk_app_name_label)) },
            supportingText = { Text(text = stringResource(R.string.apk_app_name_help)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        IconSection(
            iconDataUri = state.iconDataUri,
            onPick = onIconPicked,
            onRemove = onIconRemoved,
        )

        Button(
            onClick = onBuild,
            enabled = state.serverUrl.isNotBlank() && state.appName.isNotBlank() && !state.isBusy,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text(
                text = stringResource(
                    if (state.phase == Phase.FAILED) R.string.apk_action_rebuild else R.string.apk_action_build,
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (state.phase == Phase.FAILED) {
            OutlinedButton(
                onClick = onReset,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text(text = stringResource(R.string.apk_reset))
            }
        }

        Text(
            text = stringResource(R.string.apk_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun IconSection(iconDataUri: String?, onPick: () -> Unit, onRemove: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.apk_icon_label),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.fillMaxWidth(),
        )
        Box(
            modifier = Modifier
                .size(128.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClick = onPick),
            contentAlignment = Alignment.Center,
        ) {
            if (iconDataUri != null) {
                AsyncImage(
                    model = iconDataUri,
                    contentDescription = stringResource(R.string.apk_icon_label),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.apk_icon_remove),
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Filled.Image,
                    contentDescription = stringResource(R.string.apk_icon_pick),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(40.dp),
                )
            }
        }
        OutlinedButton(onClick = onPick) {
            Text(text = stringResource(R.string.apk_icon_pick))
        }
    }
}

@Composable
private fun BuildProgress(
    state: ApkBuildUiState,
    onDownload: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(modifier = Modifier.height(24.dp))

        when (state.phase) {
            Phase.READY -> {
                Icon(
                    imageVector = Icons.Filled.Android,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp),
                )
                Text(
                    text = stringResource(R.string.apk_ready_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                state.apkSizeBytes?.let { bytes ->
                    Text(
                        text = stringResource(R.string.apk_ready_size, formatBytes(bytes)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Button(
                    onClick = onDownload,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(imageVector = Icons.Filled.Download, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 8.dp))
                    Text(text = stringResource(R.string.apk_action_download))
                }
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                ) {
                    Icon(imageVector = Icons.Filled.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.padding(start = 8.dp))
                    Text(text = stringResource(R.string.apk_action_rebuild))
                }
            }

            else -> {
                CircularProgressIndicator(
                    progress = { state.progress / 100f },
                    modifier = Modifier.size(96.dp),
                    strokeWidth = 8.dp,
                )
                Text(
                    text = "${state.progress}%",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = when (state.phase) {
                        Phase.PREPARING -> stringResource(R.string.apk_preparing)
                        Phase.UPLOADING -> stringResource(R.string.apk_uploading)
                        else -> state.stageTextRes?.let { stringResource(it) }
                            ?: stringResource(R.string.apk_building_stage, state.progress)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LinearProgressIndicator(
                    progress = { state.progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_000_000 -> "%.1f MB".format(bytes / 1_000_000f)
    bytes >= 1_000 -> "%.0f KB".format(bytes / 1_000f)
    else -> "$bytes B"
}
