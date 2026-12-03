package ir.menuchi.app.di

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.flow.first
import androidx.lifecycle.createSavedStateHandle
import ir.menuchi.app.apkbuild.ApkBuildViewModel
import ir.menuchi.app.apkbuild.HttpApkBuildApi
import ir.menuchi.app.ui.about.AboutViewModel
import ir.menuchi.app.ui.business.BusinessViewModel
import ir.menuchi.app.ui.categories.CategoriesViewModel
import ir.menuchi.app.ui.dashboard.DashboardViewModel
import ir.menuchi.app.ui.export.ExportViewModel
import ir.menuchi.app.ui.menus.MenusViewModel
import ir.menuchi.app.ui.onboarding.OnboardingViewModel
import ir.menuchi.app.ui.preview.PreviewViewModel
import ir.menuchi.app.ui.products.ProductEditorViewModel
import ir.menuchi.app.ui.products.ProductsViewModel
import ir.menuchi.app.ui.qr.QrViewModel
import ir.menuchi.app.ui.settings.SettingsViewModel
import ir.menuchi.app.ui.splash.SplashViewModel
import ir.menuchi.app.ui.theme.ThemeViewModel

class VmFactory(private val container: AppContainer) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        val viewModel: ViewModel = when {
            modelClass.isAssignableFrom(SplashViewModel::class.java) ->
                SplashViewModel(container.settingsStore)
            modelClass.isAssignableFrom(OnboardingViewModel::class.java) ->
                OnboardingViewModel(container.settingsStore)
            modelClass.isAssignableFrom(DashboardViewModel::class.java) ->
                DashboardViewModel(
                    menuRepository = container.menuRepository,
                    categoryRepository = container.categoryRepository,
                    productRepository = container.productRepository,
                    businessRepository = container.businessRepository,
                )
            modelClass.isAssignableFrom(BusinessViewModel::class.java) ->
                BusinessViewModel(container.businessRepository)
            modelClass.isAssignableFrom(MenusViewModel::class.java) ->
                MenusViewModel(container.menuRepository, container.productRepository, container.settingsStore)
            modelClass.isAssignableFrom(CategoriesViewModel::class.java) ->
                CategoriesViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    menuRepository = container.menuRepository,
                    categoryRepository = container.categoryRepository,
                )
            modelClass.isAssignableFrom(ProductsViewModel::class.java) ->
                ProductsViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    menuRepository = container.menuRepository,
                    productRepository = container.productRepository,
                    settingsStore = container.settingsStore,
                )
            modelClass.isAssignableFrom(ProductEditorViewModel::class.java) ->
                ProductEditorViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    productRepository = container.productRepository,
                    categoryRepository = container.categoryRepository,
                )
            modelClass.isAssignableFrom(ThemeViewModel::class.java) ->
                ThemeViewModel(container.themeRepository)
            modelClass.isAssignableFrom(PreviewViewModel::class.java) ->
                PreviewViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    appContext = container.appContext,
                    menuRepository = container.menuRepository,
                    categoryRepository = container.categoryRepository,
                    productRepository = container.productRepository,
                    businessRepository = container.businessRepository,
                    themeRepository = container.themeRepository,
                    settingsStore = container.settingsStore,
                )
            modelClass.isAssignableFrom(ExportViewModel::class.java) ->
                ExportViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    exportManager = container.exportManager,
                    menuRepository = container.menuRepository,
                    settingsStore = container.settingsStore,
                    appContext = container.appContext,
                )
            modelClass.isAssignableFrom(QrViewModel::class.java) ->
                QrViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    menuRepository = container.menuRepository,
                    categoryRepository = container.categoryRepository,
                    productRepository = container.productRepository,
                    businessRepository = container.businessRepository,
                    settingsStore = container.settingsStore,
                )
            modelClass.isAssignableFrom(SettingsViewModel::class.java) ->
                SettingsViewModel(container.settingsStore)
            modelClass.isAssignableFrom(AboutViewModel::class.java) ->
                AboutViewModel()
            modelClass.isAssignableFrom(ApkBuildViewModel::class.java) ->
                ApkBuildViewModel(
                    savedStateHandle = extras.createSavedStateHandle(),
                    appContext = container.appContext,
                    menuRepository = container.menuRepository,
                    categoryRepository = container.categoryRepository,
                    productRepository = container.productRepository,
                    businessRepository = container.businessRepository,
                    themeRepository = container.themeRepository,
                    prefsProvider = { container.settingsStore.preferences.first() },
                    apkStore = container.settingsStore,
                    api = HttpApkBuildApi(),
                    ioDispatcher = kotlinx.coroutines.Dispatchers.IO,
                )
            else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
        }
        return viewModel as T
    }
}
