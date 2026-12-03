package ir.menuchi.app.export

import ir.menuchi.core.common.BackupCodec
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportManagerBackupTest {

    private fun business() = Business(
        id = 1L,
        name = "Cafe Menu",
        logoUri = null,
        description = "Cozy place",
        phone = "09121234567",
        address = "Tehran, Main St.",
        instagram = "@cafemenu",
        telegram = null,
        website = "https://cafemenu.example",
        openingHours = "9:00 - 23:00",
        currencyCode = "IRR",
    )

    private fun menu(id: Long, name: String, slug: String, active: Boolean) = Menu(
        id = id,
        name = name,
        slug = slug,
        description = "",
        isActive = active,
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

    private fun product(id: Long, menuId: Long, categoryId: Long?, price: Double?, order: Int) = Product(
        id = id,
        menuId = menuId,
        categoryId = categoryId,
        name = "Product $id",
        description = "",
        price = price,
        imageUri = null,
        isAvailable = true,
        isFeatured = false,
        displayOrder = order,
        createdAtEpochMs = 0L,
        updatedAtEpochMs = 0L,
    )

    @Test
    fun `payload maps categories to ordered indices and roundtrips through json`() {
        val menu1 = menu(1, "Main", "main", active = true)
        val menu2 = menu(2, "Drinks", "drinks", active = false)
        val cat1 = category(10, menuId = 1, order = 0)
        val cat2 = category(11, menuId = 1, order = 1)

        val payload = ExportManager.buildBackupPayload(
            business = business(),
            menus = listOf(menu1, menu2),
            categoriesByMenu = mapOf(
                1L to listOf(cat2, cat1),
                2L to emptyList(),
            ),
            productsByMenu = mapOf(
                1L to listOf(
                    product(100, 1, categoryId = 11, price = 150000.0, order = 0),
                    product(101, 1, categoryId = 999, price = null, order = 1),
                    product(102, 1, categoryId = null, price = null, order = 2),
                ),
                2L to emptyList(),
            ),
        )

        assertEquals(ExportManager.BACKUP_VERSION, payload.version)
        assertEquals("Cafe Menu", payload.business?.name)
        assertEquals("@cafemenu", payload.business?.instagram)
        assertNull(payload.business?.telegram)
        assertEquals("IRR", payload.business?.currencyCode)

        assertEquals(2, payload.menus.size)
        val mainDto = payload.menus.first()
        assertEquals("main", mainDto.slug)
        assertTrue(mainDto.isActive)
        // Categories are sorted by displayOrder regardless of input order.
        assertEquals(listOf("Category 10", "Category 11"), mainDto.categories.map { it.name })
        // categoryIndex points at the position inside the sorted category list.
        assertEquals(1, mainDto.products[0].categoryIndex)
        assertNull(mainDto.products[1].categoryIndex)
        assertNull(mainDto.products[2].categoryIndex)
        assertEquals(150000.0, mainDto.products[0].price)

        val drinksDto = payload.menus.last()
        assertEquals("drinks", drinksDto.slug)
        assertFalse(drinksDto.isActive)
        assertTrue(drinksDto.categories.isEmpty())
        assertTrue(drinksDto.products.isEmpty())

        val json = BackupCodec.encode(payload)
        assertTrue(json.contains("\"main\""))
        val decoded = BackupCodec.decode(json)
        assertEquals(payload, decoded)
    }

    @Test
    fun `payload without business keeps business null`() {
        val payload = ExportManager.buildBackupPayload(
            business = null,
            menus = emptyList(),
            categoriesByMenu = emptyMap(),
            productsByMenu = emptyMap(),
        )

        assertNull(payload.business)
        assertTrue(payload.menus.isEmpty())
        assertEquals(ExportManager.BACKUP_VERSION, payload.version)

        val decoded = BackupCodec.decode(BackupCodec.encode(payload))
        assertEquals(payload, decoded)
    }

    @Test
    fun `decode rejects unsupported backup versions`() {
        // NOTE: BackupCodec encodes with encodeDefaults=false, so the default
        // version field is omitted from encoded JSON. Build the foreign payload
        // directly instead of mutating encoded output.
        val foreignJson = """
            {
              "version": 99,
              "exportedAtEpochMs": 0,
              "business": null,
              "menus": []
            }
        """.trimIndent()

        assertThrows(IllegalArgumentException::class.java) {
            BackupCodec.decode(foreignJson)
        }
    }
}
