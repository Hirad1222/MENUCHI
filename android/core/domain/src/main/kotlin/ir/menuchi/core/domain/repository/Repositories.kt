package ir.menuchi.core.domain.repository

import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings
import kotlinx.coroutines.flow.Flow

interface MenuRepository {

    fun observeMenus(): Flow<List<Menu>>

    suspend fun getMenu(id: Long): Menu?

    suspend fun createMenu(name: String, description: String): Long

    suspend fun updateMenu(menu: Menu)

    suspend fun deleteMenu(id: Long)

    suspend fun countMenus(): Int
}

interface CategoryRepository {

    fun observeCategories(menuId: Long): Flow<List<Category>>

    suspend fun createCategory(menuId: Long, name: String, description: String, displayOrder: Int): Long

    suspend fun updateCategory(category: Category)

    suspend fun deleteCategory(id: Long)

    suspend fun reorderCategories(orderedIds: List<Long>)
}

interface ProductRepository {

    fun observeProducts(menuId: Long, query: String): Flow<List<Product>>

    suspend fun getProduct(id: Long): Product?

    suspend fun createProduct(product: Product): Long

    suspend fun updateProduct(product: Product)

    suspend fun deleteProduct(id: Long)

    suspend fun setAvailability(id: Long, available: Boolean)

    suspend fun countProducts(menuId: Long): Int
}

interface BusinessRepository {

    fun observeBusiness(): Flow<Business?>

    suspend fun getBusiness(): Business?

    suspend fun saveBusiness(business: Business)
}

interface ThemeRepository {

    fun observeTheme(): Flow<ThemeSettings?>

    suspend fun getTheme(): ThemeSettings?

    suspend fun saveTheme(theme: ThemeSettings)
}
