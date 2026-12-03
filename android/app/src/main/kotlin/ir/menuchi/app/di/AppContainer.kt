package ir.menuchi.app.di

import android.content.Context
import ir.menuchi.app.export.ExportManager
import ir.menuchi.core.database.DatabaseProvider
import ir.menuchi.core.database.repository.RoomBusinessRepository
import ir.menuchi.core.database.repository.RoomCategoryRepository
import ir.menuchi.core.database.repository.RoomMenuRepository
import ir.menuchi.core.database.repository.RoomProductRepository
import ir.menuchi.core.database.repository.RoomThemeRepository
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import ir.menuchi.core.domain.repository.ThemeRepository

class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    private val database = DatabaseProvider.create(appContext)

    val menuRepository: MenuRepository = RoomMenuRepository(database.menuDao(), database)
    val categoryRepository: CategoryRepository = RoomCategoryRepository(database.categoryDao(), database)
    val productRepository: ProductRepository = RoomProductRepository(database.productDao(), database)
    val businessRepository: BusinessRepository = RoomBusinessRepository(database.businessDao())
    val themeRepository: ThemeRepository = RoomThemeRepository(database.themeDao())

    val settingsStore: SettingsStore = SettingsStore(appContext)

    val exportManager: ExportManager by lazy {
        ExportManager(
            context = appContext,
            db = database,
            menuRepository = menuRepository,
            categoryRepository = categoryRepository,
            productRepository = productRepository,
            businessRepository = businessRepository,
            themeRepository = themeRepository,
        )
    }
}
