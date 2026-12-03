package ir.menuchi.app.qr

import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrPayloadBuilderTest {

    private fun business() = Business(
        id = 1L,
        name = "Cafe Menu",
        logoUri = null,
        description = "Cozy place",
        phone = "09121234567",
        address = "Tehran, Main St.",
        instagram = null,
        telegram = null,
        website = null,
        openingHours = "9:00 - 23:00",
        currencyCode = "IRR",
    )

    private fun menu() = Menu(
        id = 1L,
        name = "Main Menu",
        slug = "main-menu",
        description = "",
        isActive = true,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    private fun category(id: Long, name: String, order: Int) = Category(
        id = id,
        menuId = 1L,
        name = name,
        description = "",
        displayOrder = order,
    )

    private fun product(
        id: Long,
        name: String,
        categoryId: Long?,
        price: Double?,
        order: Int,
        featured: Boolean = false,
    ) = Product(
        id = id,
        menuId = 1L,
        categoryId = categoryId,
        name = name,
        description = "",
        price = price,
        imageUri = null,
        isAvailable = true,
        isFeatured = featured,
        displayOrder = order,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    @Test
    fun `payload contains business summary and menu name`() {
        val payload = QrPayloadBuilder.build(
            business = business(),
            menu = menu(),
            categories = emptyList(),
            products = emptyList(),
            currencyCode = "IRR",
            persianDigits = false,
        )

        assertTrue(payload.contains("MENUCHI"))
        assertTrue(payload.contains("Cafe Menu"))
        assertTrue(payload.contains("09121234567"))
        assertTrue(payload.contains("Tehran, Main St."))
        assertTrue(payload.contains("9:00 - 23:00"))
        assertTrue(payload.contains("Main Menu"))
    }

    @Test
    fun `payload falls back to menu name when business is missing`() {
        val payload = QrPayloadBuilder.build(
            business = null,
            menu = menu(),
            categories = emptyList(),
            products = emptyList(),
            currencyCode = "IRR",
            persianDigits = false,
        )

        assertFalse(payload.contains("Cafe Menu"))
        assertTrue(payload.contains("Main Menu"))
    }

    @Test
    fun `payload groups items under categories in display order`() {
        val categories = listOf(
            category(2, "Cold Drinks", 1),
            category(1, "Hot Drinks", 0),
        )
        val products = listOf(
            product(1, "Espresso", categoryId = 1, price = 150000.0, order = 0),
            product(2, "Iced Tea", categoryId = 2, price = 90000.0, order = 0),
            product(3, "Latte", categoryId = 1, price = 180000.0, order = 1),
        )

        val payload = QrPayloadBuilder.build(
            business = business(),
            menu = menu(),
            categories = categories,
            products = products,
            currencyCode = "IRR",
            persianDigits = false,
        )

        val hotIndex = payload.indexOf("Hot Drinks")
        val espressoIndex = payload.indexOf("- Espresso : 150,000 IRR")
        val latteIndex = payload.indexOf("- Latte : 180,000 IRR")
        val coldIndex = payload.indexOf("Cold Drinks")
        val teaIndex = payload.indexOf("- Iced Tea : 90,000 IRR")

        assertTrue(hotIndex in 0 until coldIndex)
        assertTrue(espressoIndex in hotIndex until latteIndex)
        assertTrue(latteIndex < coldIndex)
        assertTrue(teaIndex > coldIndex)
        // Categorized items are listed exactly once (no duplicate "uncategorized" copy).
        assertEquals(1, payload.split("- Iced Tea : 90,000 IRR").size - 1)
        assertEquals(1, payload.split("- Espresso : 150,000 IRR").size - 1)
    }

    @Test
    fun `uncategorized products are appended after categorized ones`() {
        val payload = QrPayloadBuilder.build(
            business = business(),
            menu = menu(),
            categories = listOf(category(1, "Hot Drinks", 0)),
            products = listOf(
                product(1, "Espresso", categoryId = 1, price = null, order = 0),
                product(2, "Water", categoryId = null, price = null, order = 1),
            ),
            currencyCode = "IRR",
            persianDigits = false,
        )

        assertTrue(payload.contains("- Espresso"))
        assertTrue(payload.contains("- Water"))
        val espressoIndex = payload.indexOf("- Espresso")
        val waterIndex = payload.indexOf("- Water")
        assertTrue(espressoIndex < waterIndex)
        // Products without a price render as plain item lines.
        assertFalse(payload.contains("- Water :"))
    }

    @Test
    fun `persian digits convert prices`() {
        val payload = QrPayloadBuilder.build(
            business = business(),
            menu = menu(),
            categories = listOf(category(1, "Hot Drinks", 0)),
            products = listOf(
                product(1, "Espresso", categoryId = 1, price = 150000.0, order = 0),
            ),
            currencyCode = "IRR",
            persianDigits = true,
        )

        assertTrue(payload.contains("۱۵۰,۰۰۰ IRR"))
        assertFalse(payload.contains("150,000"))
    }
}
