package ir.menuchi.app.testing

import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import ir.menuchi.core.domain.repository.ThemeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/** Replaces Dispatchers.Main with a test dispatcher for the duration of each test. */
class MainDispatcherRule(
    private val dispatcher: TestDispatcher = UnconfinedTestDispatcher(),
) : TestWatcher() {

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}

/** In-memory [MenuRepository] with reactive state for ViewModel tests. */
class FakeMenuRepository : MenuRepository {

    private val state = MutableStateFlow<List<Menu>>(emptyList())
    private var nextId = 1L

    val menus: List<Menu> get() = state.value

    fun seed(vararg items: Menu) {
        state.value = items.toList()
    }

    override fun observeMenus(): Flow<List<Menu>> = state

    override suspend fun getMenu(id: Long): Menu? = state.value.firstOrNull { it.id == id }

    override suspend fun createMenu(name: String, description: String): Long {
        val id = nextId++
        state.value = state.value + Menu(
            id = id,
            name = name,
            slug = "menu-$id",
            description = description,
            isActive = true,
            createdAtEpochMs = 0L,
            updatedAtEpochMs = 0L,
        )
        return id
    }

    override suspend fun updateMenu(menu: Menu) {
        state.value = state.value.map { if (it.id == menu.id) menu else it }
    }

    override suspend fun deleteMenu(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun countMenus(): Int = state.value.size
}

/** In-memory [CategoryRepository] storing categories of all menus in one list. */
class FakeCategoryRepository : CategoryRepository {

    private val state = MutableStateFlow<List<Category>>(emptyList())
    private var nextId = 1L

    val categories: List<Category> get() = state.value

    fun seed(vararg items: Category) {
        state.value = items.toList()
    }

    override fun observeCategories(menuId: Long): Flow<List<Category>> =
        state.map { list -> list.filter { it.menuId == menuId } }

    override suspend fun createCategory(
        menuId: Long,
        name: String,
        description: String,
        displayOrder: Int,
    ): Long {
        val id = nextId++
        state.value = state.value + Category(
            id = id,
            menuId = menuId,
            name = name,
            description = description,
            displayOrder = displayOrder,
        )
        return id
    }

    override suspend fun updateCategory(category: Category) {
        state.value = state.value.map { if (it.id == category.id) category else it }
    }

    override suspend fun deleteCategory(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun reorderCategories(orderedIds: List<Long>) {
        state.value = state.value.map { category ->
            val index = orderedIds.indexOf(category.id)
            if (index >= 0) category.copy(displayOrder = index) else category
        }
    }
}

/** In-memory [ProductRepository] with query filtering by product name. */
class FakeProductRepository : ProductRepository {

    private val state = MutableStateFlow<List<Product>>(emptyList())
    private var nextId = 1L

    val products: List<Product> get() = state.value

    fun seed(vararg items: Product) {
        state.value = items.toList()
    }

    override fun observeProducts(menuId: Long, query: String): Flow<List<Product>> =
        state.map { list ->
            list.filter { product ->
                product.menuId == menuId &&
                    (query.isBlank() || product.name.contains(query.trim(), ignoreCase = true))
            }
        }

    override suspend fun getProduct(id: Long): Product? = state.value.firstOrNull { it.id == id }

    override suspend fun createProduct(product: Product): Long {
        val id = nextId++
        state.value = state.value + product.copy(id = id)
        return id
    }

    override suspend fun updateProduct(product: Product) {
        state.value = state.value.map { if (it.id == product.id) product else it }
    }

    override suspend fun deleteProduct(id: Long) {
        state.value = state.value.filterNot { it.id == id }
    }

    override suspend fun setAvailability(id: Long, available: Boolean) {
        state.value = state.value.map {
            if (it.id == id) it.copy(isAvailable = available) else it
        }
    }

    override suspend fun countProducts(menuId: Long): Int =
        state.value.count { it.menuId == menuId }
}

/** In-memory [BusinessRepository] holding a single optional profile row. */
class FakeBusinessRepository : BusinessRepository {

    private val state = MutableStateFlow<Business?>(null)

    fun seed(business: Business?) {
        state.value = business
    }

    override fun observeBusiness(): Flow<Business?> = state

    override suspend fun getBusiness(): Business? = state.value

    override suspend fun saveBusiness(business: Business) {
        state.value = business
    }
}

/** In-memory [ThemeRepository] holding a single optional theme row. */
class FakeThemeRepository : ThemeRepository {

    private val state = MutableStateFlow<ThemeSettings?>(null)

    fun seed(theme: ThemeSettings?) {
        state.value = theme
    }

    override fun observeTheme(): Flow<ThemeSettings?> = state

    override suspend fun getTheme(): ThemeSettings? = state.value

    override suspend fun saveTheme(theme: ThemeSettings) {
        state.value = theme
    }
}
