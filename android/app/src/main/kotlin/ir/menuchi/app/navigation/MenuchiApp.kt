package ir.menuchi.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ir.menuchi.app.di.AppContainer
import ir.menuchi.app.di.SettingsStore
import ir.menuchi.app.ui.about.AboutScreen
import ir.menuchi.app.ui.apkbuilder.ApkBuilderScreen
import ir.menuchi.app.ui.business.BusinessProfileScreen
import ir.menuchi.app.ui.categories.CategoriesScreen
import ir.menuchi.app.ui.dashboard.DashboardScreen
import ir.menuchi.app.ui.export.ExportScreen
import ir.menuchi.app.ui.menus.MenusScreen
import ir.menuchi.app.ui.onboarding.OnboardingScreen
import ir.menuchi.app.ui.preview.PreviewScreen
import ir.menuchi.app.ui.products.ProductEditorScreen
import ir.menuchi.app.ui.products.ProductsScreen
import ir.menuchi.app.ui.qr.QrScreen
import ir.menuchi.app.ui.settings.SettingsScreen
import ir.menuchi.app.ui.settings.applyAppLocale
import ir.menuchi.app.ui.splash.SplashScreen
import ir.menuchi.app.ui.theme.ThemeScreen

object MenuchiRoutes {
    const val SPLASH = "splash"
    const val ONBOARDING = "onboarding"
    const val DASHBOARD = "dashboard"
    const val BUSINESS = "business"
    const val MENUS = "menus"
    const val MENU_CATEGORIES = "menu/{menuId}/categories"
    const val MENU_PRODUCTS = "menu/{menuId}/products"
    const val MENU_PRODUCT_EDITOR = "menu/{menuId}/product_editor?productId={productId}"
    const val THEME = "theme"
    const val PREVIEW = "preview/{menuId}"
    const val EXPORT = "export/{menuId}"
    const val QR = "qr/{menuId}"
    const val APK_BUILDER = "apk_builder/{menuId}"
    const val SETTINGS = "settings"
    const val ABOUT = "about"

    fun menuCategories(menuId: Long) = "menu/$menuId/categories"
    fun menuProducts(menuId: Long) = "menu/$menuId/products"
    fun productEditor(menuId: Long, productId: Long?) =
        "menu/$menuId/product_editor" + (productId?.let { "?productId=$it" } ?: "")
    fun preview(menuId: Long) = "preview/$menuId"
    fun export(menuId: Long) = "export/$menuId"
    fun qr(menuId: Long) = "qr/$menuId"
    fun apkBuilder(menuId: Long) = "apk_builder/$menuId"
}

@Composable
fun MenuchiApp(container: AppContainer) {
    val navController = rememberNavController()
    val prefs by container.settingsStore.preferences.collectAsState(initial = null)

    LaunchedEffect(prefs) {
        prefs?.let { applyAppLocale(it.language) }
    }

    val systemDirection = LocalLayoutDirection.current
    val direction = when (prefs?.language) {
        SettingsStore.LANGUAGE_FA -> LayoutDirection.Rtl
        SettingsStore.LANGUAGE_EN -> LayoutDirection.Ltr
        else -> systemDirection
    }

    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        NavHost(navController = navController, startDestination = MenuchiRoutes.SPLASH) {
            composable(MenuchiRoutes.SPLASH) {
                SplashScreen(container) { onboardingCompleted ->
                    val target =
                        if (onboardingCompleted) MenuchiRoutes.DASHBOARD else MenuchiRoutes.ONBOARDING
                    navController.navigate(target) {
                        popUpTo(MenuchiRoutes.SPLASH) { inclusive = true }
                    }
                }
            }
            composable(MenuchiRoutes.ONBOARDING) {
                OnboardingScreen(container) {
                    navController.navigate(MenuchiRoutes.DASHBOARD) {
                        popUpTo(MenuchiRoutes.ONBOARDING) { inclusive = true }
                    }
                }
            }
            composable(MenuchiRoutes.DASHBOARD) {
                DashboardScreen(
                    container = container,
                    onOpenBusiness = { navController.navigate(MenuchiRoutes.BUSINESS) },
                    onOpenMenus = { navController.navigate(MenuchiRoutes.MENUS) },
                    onOpenMenu = { menuId -> navController.navigate(MenuchiRoutes.menuProducts(menuId)) },
                    onOpenSettings = { navController.navigate(MenuchiRoutes.SETTINGS) },
                    onOpenAbout = { navController.navigate(MenuchiRoutes.ABOUT) },
                )
            }
            composable(MenuchiRoutes.BUSINESS) {
                BusinessProfileScreen(container) { navController.popBackStack() }
            }
            composable(MenuchiRoutes.MENUS) {
                MenusScreen(
                    container = container,
                    onOpenCategories = { menuId -> navController.navigate(MenuchiRoutes.menuCategories(menuId)) },
                    onOpenProducts = { menuId -> navController.navigate(MenuchiRoutes.menuProducts(menuId)) },
                    onOpenTheme = { navController.navigate(MenuchiRoutes.THEME) },
                    onOpenPreview = { menuId -> navController.navigate(MenuchiRoutes.preview(menuId)) },
                    onOpenExport = { menuId -> navController.navigate(MenuchiRoutes.export(menuId)) },
                    onOpenQr = { menuId -> navController.navigate(MenuchiRoutes.qr(menuId)) },
                    onOpenApk = { menuId -> navController.navigate(MenuchiRoutes.apkBuilder(menuId)) },
                )
            }
            composable(
                route = MenuchiRoutes.MENU_CATEGORIES,
                arguments = listOf(navArgument("menuId") { type = NavType.LongType }),
            ) {
                CategoriesScreen(container) { navController.popBackStack() }
            }
            composable(
                route = MenuchiRoutes.MENU_PRODUCTS,
                arguments = listOf(navArgument("menuId") { type = NavType.LongType }),
            ) { entry ->
                val menuId = entry.arguments?.getLong("menuId") ?: 0L
                ProductsScreen(
                    container = container,
                    onAddProduct = { navController.navigate(MenuchiRoutes.productEditor(menuId, null)) },
                    onEditProduct = { productId ->
                        navController.navigate(MenuchiRoutes.productEditor(menuId, productId))
                    },
                )
            }
            composable(
                route = MenuchiRoutes.MENU_PRODUCT_EDITOR,
                arguments = listOf(
                    navArgument("menuId") { type = NavType.LongType },
                    navArgument("productId") {
                        type = NavType.LongType
                        nullable = true
                        defaultValue = null
                    },
                ),
            ) {
                ProductEditorScreen(container) { navController.popBackStack() }
            }
            composable(MenuchiRoutes.THEME) {
                ThemeScreen(container) { navController.popBackStack() }
            }
            composable(
                route = MenuchiRoutes.PREVIEW,
                arguments = listOf(navArgument("menuId") { type = NavType.LongType }),
            ) {
                PreviewScreen(container) { navController.popBackStack() }
            }
            composable(
                route = MenuchiRoutes.EXPORT,
                arguments = listOf(navArgument("menuId") { type = NavType.LongType }),
            ) { entry ->
                val menuId = entry.arguments?.getLong("menuId") ?: 0L
                ExportScreen(
                    container = container,
                    onOpenQr = { navController.navigate(MenuchiRoutes.qr(menuId)) },
                    onOpenApk = { navController.navigate(MenuchiRoutes.apkBuilder(menuId)) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = MenuchiRoutes.QR,
                arguments = listOf(navArgument("menuId") { type = NavType.LongType }),
            ) {
                QrScreen(container) { navController.popBackStack() }
            }
            composable(
                route = MenuchiRoutes.APK_BUILDER,
                arguments = listOf(navArgument("menuId") { type = NavType.LongType }),
            ) {
                ApkBuilderScreen(container) { navController.popBackStack() }
            }
            composable(MenuchiRoutes.SETTINGS) {
                SettingsScreen(
                    container = container,
                    onOpenAbout = { navController.navigate(MenuchiRoutes.ABOUT) },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(MenuchiRoutes.ABOUT) {
                AboutScreen(container) { navController.popBackStack() }
            }
        }
    }
}
