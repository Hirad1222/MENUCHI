package ir.menuchi.app.ui.preview

import android.content.Context
import android.webkit.WebView
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.menuchi.app.R
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.util.ImageEmbedder
import ir.menuchi.app.di.VmFactory
import ir.menuchi.core.common.HtmlMenuGenerator
import ir.menuchi.core.common.HtmlOptions
import ir.menuchi.core.designsystem.components.EmptyState
import ir.menuchi.core.designsystem.components.LoadingState
import ir.menuchi.core.designsystem.components.MenuchiTopBar
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.ThemeSettings
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import ir.menuchi.core.domain.repository.ThemeRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PreviewUiState(
    val isLoading: Boolean = true,
    val isError: Boolean = false,
    val html: String? = null,
    val menuName: String = "",
)

class PreviewViewModel(
    savedStateHandle: SavedStateHandle,
    private val appContext: Context,
    private val menuRepository: MenuRepository,
    private val categoryRepository: CategoryRepository,
    private val productRepository: ProductRepository,
    private val businessRepository: BusinessRepository,
    private val themeRepository: ThemeRepository,
    private val settingsStore: SettingsStore,
) : ViewModel() {

    val menuId: Long = savedStateHandle.get<Long>(KEY_MENU_ID) ?: 0L

    private val _state = MutableStateFlow(PreviewUiState())
    val state: StateFlow<PreviewUiState> = _state.asStateFlow()

    /** Builds the HTML with the current data and renders it in the WebView. */
    fun load(darkMode: Boolean) {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, isError = false) }
            try {
                val menu = menuRepository.getMenu(menuId)
                    ?: error("Menu $menuId was not found")
                val business = businessRepository.getBusiness() ?: defaultBusiness()
                val categories = categoryRepository.observeCategories(menuId).first()
                val products = productRepository.observeProducts(menuId, "").first()
                val theme = themeRepository.getTheme() ?: defaultTheme()
                val prefs = settingsStore.preferences.first()
                val localeTag = if (prefs.language == SettingsStore.LANGUAGE_FA) "fa" else "en"
                val html = HtmlMenuGenerator.generate(
                    business = business,
                    menu = menu,
                    categories = categories,
                    products = products,
                    theme = theme,
                    options = HtmlOptions(
                        localeTag = localeTag,
                        darkMode = darkMode,
                        persianDigits = prefs.persianDigits,
                        // Embed local images so the WebView (which blocks file://
                        // subresources) can actually render product photos.
                        imageResolver = { imageUri -> ImageEmbedder.embed(appContext, imageUri) },
                    ),
                )
                _state.update {
                    it.copy(isLoading = false, isError = false, html = html, menuName = menu.name)
                }
            } catch (throwable: Throwable) {
                _state.update { it.copy(isLoading = false, isError = true, html = null) }
            }
        }
    }

    private fun defaultBusiness() = Business(
        id = ir.menuchi.app.export.Defaults.BUSINESS_ROW_ID,
        name = "",
        logoUri = null,
        description = "",
        phone = "",
        address = "",
        instagram = null,
        telegram = null,
        website = null,
        openingHours = "",
        currencyCode = SettingsStore.DEFAULT_CURRENCY,
    )

    private fun defaultTheme() = ThemeSettings(
        id = ir.menuchi.app.export.Defaults.BUSINESS_ROW_ID,
        primaryColorHex = "#0E7C4A",
        accentColorHex = "#4CAF50",
        layoutStyle = LayoutStyle.LIST,
        showPrices = true,
        persianDigits = false,
        defaultLocale = "fa",
    )

    companion object {
        const val KEY_MENU_ID = "menuId"
    }
}

private object PreviewConstants {
    const val BUSINESS_ROW_ID = 1L
}

@Composable
fun PreviewScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: PreviewViewModel = viewModel(factory = remember { VmFactory(container) })
    val state by viewModel.state.collectAsState()
    val darkMode = isSystemInDarkTheme()

    val context = LocalContext.current
    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
        }
    }

    DisposableEffect(Unit) {
        onDispose { webView.destroy() }
    }

    LaunchedEffect(darkMode) {
        viewModel.load(darkMode = darkMode)
    }

    LaunchedEffect(state.html) {
        state.html?.let { html ->
            webView.loadDataWithBaseURL("https://menuchi.local/", html, "text/html", "utf-8", null)
        }
    }

    Scaffold(
        topBar = {
            MenuchiTopBar(
                title = stringResource(R.string.menu_action_preview),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { viewModel.load(darkMode = darkMode) }) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.preview_reload),
                        )
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading -> LoadingState()
            state.isError -> EmptyState(
                icon = Icons.Filled.MenuBook,
                title = stringResource(R.string.preview_error),
                subtitle = "",
                actionLabel = stringResource(R.string.preview_reload),
                onAction = { viewModel.load(darkMode = darkMode) },
            )
            else -> AndroidView(
                factory = { webView },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
        }
    }
}
