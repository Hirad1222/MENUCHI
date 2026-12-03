package ir.menuchi.app.ui.dashboard

import ir.menuchi.app.testing.FakeBusinessRepository
import ir.menuchi.app.testing.FakeCategoryRepository
import ir.menuchi.app.testing.FakeMenuRepository
import ir.menuchi.app.testing.FakeProductRepository
import ir.menuchi.app.testing.MainDispatcherRule
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val menuRepository = FakeMenuRepository()
    private val categoryRepository = FakeCategoryRepository()
    private val productRepository = FakeProductRepository()
    private val businessRepository = FakeBusinessRepository()

    private fun menu(id: Long, name: String) = Menu(
        id = id,
        name = name,
        slug = "menu-$id",
        description = "",
        isActive = true,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    private fun category(id: Long, menuId: Long, order: Int) = Category(
        id = id,
        menuId = menuId,
        name = "Category $id",
        description = "",
        displayOrder = order,
    )

    private fun product(id: Long, menuId: Long) = Product(
        id = id,
        menuId = menuId,
        categoryId = null,
        name = "Product $id",
        description = "",
        price = null,
        imageUri = null,
        isAvailable = true,
        isFeatured = false,
        displayOrder = 0,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    private fun seedData() {
        menuRepository.seed(menu(1, "Cafe"), menu(2, "Bar"))
        categoryRepository.seed(
            category(10, menuId = 1, order = 0),
            category(11, menuId = 1, order = 1),
            category(12, menuId = 2, order = 0),
        )
        productRepository.seed(
            product(100, menuId = 1),
            product(101, menuId = 1),
            product(102, menuId = 1),
            product(200, menuId = 2),
        )
    }

    @Test
    fun `live counts and menu list are exposed`() = runTest {
        seedData()
        val viewModel = DashboardViewModel(
            menuRepository = menuRepository,
            categoryRepository = categoryRepository,
            productRepository = productRepository,
            businessRepository = businessRepository,
        )

        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertFalse(state.isError)
        assertEquals(2, state.menuCount)
        assertEquals(3, state.categoryCount)
        assertEquals(4, state.productCount)
        assertEquals(listOf("Cafe", "Bar"), state.menus.map { it.name })
    }

    @Test
    fun `empty repository yields zero counts and empty list`() = runTest {
        val viewModel = DashboardViewModel(
            menuRepository = menuRepository,
            categoryRepository = categoryRepository,
            productRepository = productRepository,
            businessRepository = businessRepository,
        )

        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertEquals(0, state.menuCount)
        assertEquals(0, state.categoryCount)
        assertEquals(0, state.productCount)
        assertTrue(state.menus.isEmpty())
    }

    @Test
    fun `business profile completion reflects saved business`() = runTest {
        seedData()
        val viewModel = DashboardViewModel(
            menuRepository = menuRepository,
            categoryRepository = categoryRepository,
            productRepository = productRepository,
            businessRepository = businessRepository,
        )
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()
        assertFalse(viewModel.state.value.isBusinessComplete)

        businessRepository.seed(
            Business(
                id = 1L,
                name = "Cafe Menu",
                logoUri = null,
                description = "",
                phone = "",
                address = "",
                instagram = null,
                telegram = null,
                website = null,
                openingHours = "",
                currencyCode = "IRR",
            ),
        )
        advanceUntilIdle()

        assertTrue(viewModel.state.value.isBusinessComplete)
        assertEquals("Cafe Menu", viewModel.state.value.business?.name)
    }

    @Test
    fun `createMenu adds a menu and updates the state`() = runTest {
        seedData()
        val viewModel = DashboardViewModel(
            menuRepository = menuRepository,
            categoryRepository = categoryRepository,
            productRepository = productRepository,
            businessRepository = businessRepository,
        )
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()

        val created = viewModel.createMenu("Bakery", "Fresh bread")
        advanceUntilIdle()

        assertTrue(created)
        assertEquals(3, viewModel.state.value.menuCount)
        assertEquals(3, viewModel.state.value.menus.size)
        assertEquals(3, menuRepository.countMenus())
    }

    @Test
    fun `createMenu rejects a blank name`() = runTest {
        seedData()
        val viewModel = DashboardViewModel(
            menuRepository = menuRepository,
            categoryRepository = categoryRepository,
            productRepository = productRepository,
            businessRepository = businessRepository,
        )
        backgroundScope.launch { viewModel.state.collect {} }
        advanceUntilIdle()

        val created = viewModel.createMenu("   ", "ignored")

        assertFalse(created)
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.menuCount)
    }
}
