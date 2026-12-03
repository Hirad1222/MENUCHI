package ir.menuchi.core.common

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private fun payload() = BackupPayload(
        version = 1,
        exportedAtEpochMs = 1_700_000_000_000,
        business = BusinessDto(
            name = "Roozan Cafe",
            logoUri = null,
            description = "Cozy cafe",
            phone = "021-12345678",
            address = "Tehran, Valiasr St.",
            instagram = "roozan",
            telegram = null,
            website = null,
            openingHours = "8:00 - 23:00",
            currencyCode = "IRR"
        ),
        menus = listOf(
            MenuDto(
                name = "Summer Menu",
                slug = "summer-menu",
                description = "Seasonal specials",
                isActive = true,
                categories = listOf(
                    CategoryDto(name = "Drinks", description = "Hot and cold", displayOrder = 0)
                ),
                products = listOf(
                    ProductDto(
                        categoryIndex = 0,
                        name = "Espresso",
                        description = "Double shot",
                        price = 45000.0,
                        imageUri = null,
                        isAvailable = true,
                        isFeatured = true,
                        displayOrder = 1
                    ),
                    ProductDto(
                        categoryIndex = null,
                        name = "Cheesecake",
                        description = "New York style",
                        price = null,
                        imageUri = null,
                        isAvailable = false,
                        isFeatured = false,
                        displayOrder = 2
                    )
                )
            )
        )
    )

    @Test
    fun `encode and decode round trip preserves all fields`() {
        val original = payload()
        val restored = BackupCodec.decode(BackupCodec.encode(original))

        assertEquals(original, restored)
        assertEquals(1, restored.version)
        assertEquals(1_700_000_000_000, restored.exportedAtEpochMs)
        assertEquals("Roozan Cafe", restored.business?.name)
        assertEquals("021-12345678", restored.business?.phone)
        assertEquals(1, restored.menus.size)

        val menu = restored.menus.first()
        assertEquals("Summer Menu", menu.name)
        assertEquals("summer-menu", menu.slug)
        assertEquals(1, menu.categories.size)
        assertEquals(2, menu.products.size)

        val espresso = menu.products.first()
        assertEquals(0, espresso.categoryIndex)
        assertEquals(45000.0, espresso.price!!, 0.0)
        assertTrue(espresso.isFeatured)
        assertTrue(espresso.isAvailable)

        val cheesecake = menu.products.last()
        assertNull(cheesecake.categoryIndex)
        assertNull(cheesecake.price)
        assertFalse(cheesecake.isAvailable)
    }

    @Test
    fun `encoded payload is pretty printed with version one`() {
        val json = BackupCodec.encode(payload())
        assertTrue(json.contains("\"version\": 1"))
        assertTrue(json.contains('\n'))
    }

    @Test(expected = SerializationException::class)
    fun `malformed json throws a serialization exception`() {
        BackupCodec.decode("{ this is not json")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unsupported backup version throws an illegal argument exception`() {
        val future = payload().copy(version = 2)
        BackupCodec.decode(BackupCodec.encode(future))
    }

    @Test
    fun `unknown keys are ignored when decoding`() {
        val raw = """
            {
              "version": 1,
              "exportedAtEpochMs": 123,
              "business": null,
              "menus": [],
              "unknownField": "ignored"
            }
        """.trimIndent()

        val payload = BackupCodec.decode(raw)

        assertEquals(1, payload.version)
        assertEquals(123, payload.exportedAtEpochMs)
        assertNull(payload.business)
        assertEquals(0, payload.menus.size)
    }
}
