package ir.menuchi.app.apkbuild

import android.content.Context
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.menuchi.app.R
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.util.ImageEmbedder
import ir.menuchi.core.common.HtmlMenuGenerator
import ir.menuchi.core.common.HtmlOptions
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import ir.menuchi.core.domain.repository.ThemeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URI

/**
 * Orchestrates "menu -> standalone APK" builds.
 *
 * State machine:
 *   Editing -> Preparing (render HTML + icon, offline) -> Uploading
 *           -> Building (poll progress %) -> Ready (download URL)
 *           -> Failed (typed, user-readable error) -retries-> Editing
 *
 * The last build (server url + id + token) persists in DataStore, so leaving
 * the screen, a crash or a process death never loses a running build: the VM
 * re-attaches to it on startup.
 */
class ApkBuildViewModel(
    savedStateHandle: SavedStateHandle,
    /** Application context; null in unit tests (only used for image embedding). */
    private val appContext: Context?,
    private val menuRepository: MenuRepository,
    private val categoryRepository: CategoryRepository,
    private val productRepository: ProductRepository,
    private val businessRepository: BusinessRepository,
    private val themeRepository: ThemeRepository,
    private val prefsProvider: suspend () -> ir.menuchi.app.di.UiPreferences?,
    private val apkStore: ApkBuildStore,
    private val api: ApkBuildApi,
    /** Injected so tests run the whole pipeline on the virtual scheduler. */
    private val ioDispatcher: kotlin.coroutines.CoroutineContext = kotlinx.coroutines.Dispatchers.IO,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L

    private val _state = MutableStateFlow(ApkBuildUiState())
    val state: StateFlow<ApkBuildUiState> = _state.asStateFlow()

    private var pollJob: Job? = null

    init {
        viewModelScope.launch {
            // Prefill app name + server URL; re-attach to a previous build.
            val prefs = runCatching { prefsProvider() }.getOrNull()
            val saved = runCatching { apkStore.lastBuild() }.getOrNull()
            val business = runCatching { businessRepository.getBusiness() }.getOrNull()
            val menu = runCatching { menuRepository.getMenu(menuId) }.getOrNull()
            _state.update { current ->
                current.copy(
                    serverUrl = saved?.serverUrl.orEmpty(),
                    appName = menu?.name?.takeIf { it.isNotBlank() }
                        ?: business?.name?.takeIf { it.isNotBlank() }
                        ?: saved?.appName.orEmpty(),
                )
            }
            reattachToSavedBuild(saved)
        }
    }

    private suspend fun reattachToSavedBuild(saved: ir.menuchi.app.di.ApkBuildPrefs?) {
        if (saved == null || saved.serverUrl.isBlank()) return
        _state.update { it.copy(serverUrl = saved.serverUrl, appName = it.appName.ifBlank { saved.appName }) }
        pollJob?.cancel()
        pollJob = viewModelScope.launch { pollLoop(saved.serverUrl, saved.buildId, saved.accessToken) }
    }

    fun onServerUrlChange(value: String) = _state.update { it.copy(serverUrl = value, messageRes = null) }

    fun onAppNameChange(value: String) = _state.update { it.copy(appName = value) }

    fun onIconPicked(dataUri: String?) = _state.update { it.copy(iconDataUri = dataUri) }

    fun dismissMessage() = _state.update { it.copy(messageRes = null, messageDetail = null) }

    /** Entry point for "Build" / "Rebuild". Never throws. */
    fun startBuild() {
        if (_state.value.isBusy) return
        pollJob?.cancel()
        viewModelScope.launch {
            _state.update { it.copy(phase = Phase.PREPARING, messageRes = null, messageDetail = null, progress = 0) }

            // 1. validate server URL
            val serverUrl = _state.value.serverUrl.trim()
            if (!isValidServerUrl(serverUrl)) {
                _state.update { it.copy(phase = Phase.EDITING, messageRes = R.string.apk_error_invalid) }
                return@launch
            }
            val appName = _state.value.appName.trim()
            if (appName.isEmpty()) {
                _state.update { it.copy(phase = Phase.EDITING, messageRes = R.string.apk_error_prepare) }
                return@launch
            }

            // 2. render self-contained menu HTML (light + dark), images embedded
            val prefs = runCatching { prefsProvider() }.getOrNull()
            val localeTag = if (prefs?.language == SettingsStore.LANGUAGE_FA) "fa" else "en"
            val prepared = prepareHtml(persianDigits = prefs?.persianDigits ?: false, localeTag = localeTag)
            if (prepared == null) {
                _state.update { it.copy(phase = Phase.EDITING, messageRes = R.string.apk_error_prepare) }
                return@launch
            }

            // 3. upload
            _state.update { it.copy(phase = Phase.UPLOADING) }
            val created = runCatching {
                api.create(
                    serverUrl,
                    ApkBuildRequest(
                        appName = appName,
                        menuHtmlLight = prepared.first,
                        menuHtmlDark = prepared.second,
                        iconBase64 = _state.value.iconDataUri,
                        locale = if (localeTag.startsWith("fa")) "fa" else "en",
                    ),
                )
            }.getOrElse { throwable ->
                _state.update { it.copy(phase = Phase.EDITING, messageRes = messageFor(throwable)) }
                return@launch
            }

            runCatching {
                apkStore.saveBuild(
                    ir.menuchi.app.di.ApkBuildPrefs(
                        serverUrl = serverUrl,
                        buildId = created.id,
                        accessToken = created.accessToken,
                        appName = appName,
                    ),
                )
            }

            _state.update {
                it.copy(
                    phase = Phase.BUILDING,
                    progress = created.progress.coerceIn(0, 100),
                    stageTextRes = R.string.apk_stage_queued,
                    activeBuildId = created.id,
                    activeToken = created.accessToken,
                )
            }
            pollJob = viewModelScope.launch { pollLoop(serverUrl, created.id, created.accessToken) }
        }
    }

    /** Clears the saved build so the user can start a fresh one. */
    fun resetBuild() {
        pollJob?.cancel()
        viewModelScope.launch { runCatching { apkStore.clearBuild() } }
        _state.update { ApkBuildUiState(serverUrl = _state.value.serverUrl, appName = _state.value.appName) }
    }

    private suspend fun prepareHtml(
        persianDigits: Boolean,
        localeTag: String,
    ): Pair<String, String>? = runCatching {
        withContext(ioDispatcher) {
            val menu = menuRepository.getMenu(menuId) ?: error("menu missing")
            val business = businessRepository.getBusiness()
                ?: ir.menuchi.app.export.Defaults.defaultBusiness()
            val categories = categoryRepository.observeCategories(menuId).first()
            val products = productRepository.observeProducts(menuId, "").first()
            val theme = themeRepository.getTheme() ?: ir.menuchi.app.export.Defaults.defaultTheme()

            fun options(dark: Boolean) = HtmlOptions(
                localeTag = localeTag,
                darkMode = dark,
                persianDigits = persianDigits,
                includeJsonLd = false, // wrapper is offline; JSON-LD is for web crawlers
                imageResolver = { imageUri -> appContext?.let { ImageEmbedder.embed(it, imageUri) } },
            )

            val light = HtmlMenuGenerator.generate(business, menu, categories, products, theme, options(false))
            val dark = HtmlMenuGenerator.generate(business, menu, categories, products, theme, options(true))
            // Sanity: HTML must be complete (upload fails fast otherwise).
            check(light.contains("</html>")) { "light html truncated" }
            check(dark.contains("</html>")) { "dark html truncated" }
            light to dark
        }
    }.getOrNull()

    private suspend fun pollLoop(serverUrl: String, buildId: String, accessToken: String) {
        var attempts = 0
        val maxAttempts = 450 // 15 minutes at 2s
        while (attempts < maxAttempts) {
            val status: ApkBuildStatus = try {
                api.status(serverUrl, buildId, accessToken)
            } catch (throwable: Throwable) {
                // Transient network hiccups should not kill a running build:
                // retry quietly a few times, then surface a typed message.
                attempts += 1
                val networkDown = throwable is ApkApiException &&
                    throwable.category != ApkApiException.Category.HTTP
                if (networkDown && attempts % 5 != 0) {
                    delay(POLL_INTERVAL_MS)
                    continue
                }
                val gone = throwable is ApkApiException &&
                    throwable.category == ApkApiException.Category.HTTP &&
                    throwable.httpCode == 404
                _state.update {
                    it.copy(
                        phase = Phase.FAILED,
                        messageRes = if (gone) R.string.apk_error_server_unreachable else messageFor(throwable),
                        messageDetail = (throwable as? ApkApiException)?.serverMessage,
                    )
                }
                return
            }

            when (status.status) {
                "READY" -> {
                    _state.update {
                        it.copy(
                            phase = Phase.READY,
                            progress = 100,
                            downloadUrl = status.downloadUrl,
                            apkSizeBytes = status.sizeBytes,
                            messageRes = null,
                        )
                    }
                    return
                }
                "FAILED" -> {
                    _state.update {
                        it.copy(
                            phase = Phase.FAILED,
                            messageRes = R.string.apk_failed_title,
                            messageDetail = status.error?.lineSequence()?.firstOrNull() ?: status.error,
                        )
                    }
                    return
                }
                else -> {
                    _state.update { current ->
                        current.copy(
                            phase = Phase.BUILDING,
                            progress = status.progress.coerceIn(0, 99),
                            stageTextRes = stageResFor(status.stage, current.stageTextRes ?: R.string.apk_stage_queued),
                        )
                    }
                }
            }
            attempts += 1
            delay(POLL_INTERVAL_MS)
        }
        _state.update { it.copy(phase = Phase.FAILED, messageRes = R.string.apk_error_server_unreachable) }
    }

    private fun stageResFor(stage: String, previous: Int): Int = when (stage) {
        "queued" -> R.string.apk_stage_queued
        "preparing" -> R.string.apk_stage_preparing
        "configuring" -> R.string.apk_stage_configuring
        "compiling" -> R.string.apk_stage_compiling
        "packaging" -> R.string.apk_stage_packaging
        "signing" -> R.string.apk_stage_signing
        "ready" -> R.string.apk_ready_title
        else -> previous
    }

    private fun messageFor(throwable: Throwable): Int = when (throwable) {
        is ApkApiException -> when (throwable.category) {
            ApkApiException.Category.NETWORK -> R.string.apk_error_server_unreachable
            ApkApiException.Category.PROTOCOL -> R.string.apk_error_server_unreachable
            ApkApiException.Category.HTTP -> R.string.apk_error_server
        }
        is IOException -> R.string.apk_error_server_unreachable
        else -> R.string.apk_error_prepare
    }

    fun downloadUrl(): String? {
        val current = _state.value
        val id = current.activeBuildId ?: return null
        val token = current.activeToken ?: return null
        val url = current.serverUrl.trim()
        if (!isValidServerUrl(url)) return null
        return (api as? HttpApkBuildApi)?.downloadUrl(url, id, token)
            ?: "${url.trimEnd('/')}/api/apk-builds/$id/download?token=$token"
    }

    companion object {
        const val KEY_MENU_ID = "menuId"
        private const val POLL_INTERVAL_MS = 2_000L

        fun isValidServerUrl(value: String): Boolean = runCatching {
            val uri = URI(value.trim())
            (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }
}

/** @suppress Used by the screen. */
enum class Phase { EDITING, PREPARING, UPLOADING, BUILDING, READY, FAILED }

data class ApkBuildUiState(
    val phase: Phase = Phase.EDITING,
    val serverUrl: String = "",
    val appName: String = "",
    val iconDataUri: String? = null,
    val progress: Int = 0,
    @StringRes val stageTextRes: Int? = null,
    @StringRes val messageRes: Int? = null,
    val messageDetail: String? = null,
    val downloadUrl: String? = null,
    val apkSizeBytes: Long? = null,
    val activeBuildId: String? = null,
    val activeToken: String? = null,
) {
    val isBusy: Boolean
        get() = phase == Phase.PREPARING || phase == Phase.UPLOADING || phase == Phase.BUILDING
}
