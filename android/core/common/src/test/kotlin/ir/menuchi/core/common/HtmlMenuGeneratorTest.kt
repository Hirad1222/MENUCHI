package ir.menuchi.core.common

import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlMenuGeneratorTest {

    private fun business() = Business(
        id = 1,
        name = "Roozan Cafe",
        logoUri = null,
        description = "Cozy cafe in the heart of the city",
        phone = "021-12345678",
        address = "Tehran, Valiasr St.",
        instagram = null,
        telegram = null,
        website = null,
        openingHours = "8:00 - 23:00",
        currencyCode = "IRR"
    )

    private fun menu() = Menu(
        id = 1,
        name = "Summer Menu",
        slug = "summer-menu",
        description = "Seasonal specials",
        isActive = true,
        createdAtEpochMs = 1L,
        updatedAtEpochMs = 1L
    )

    private fun categories() = listOf(
        Category(id = 10, menuId = 1, name = "Drinks", description = "Hot and cold", displayOrder = 0)
    )

    private fun products() = listOf(
        Product(
            id = 1,
            menuId = 1,
            categoryId = 10,
            name = "Espresso",
            description = "Double shot",
            price = 45000.0,
            imageUri = null,
            isAvailable = true,
            isFeatured = true,
            displayOrder = 1,
            createdAtEpochMs = 1,
            updatedAtEpochMs = 1
        ),
        Product(
            id = 2,
            menuId = 1,
            categoryId = null,
            name = "Cheesecake",
            description = "New York style",
            price = 120000.0,
            imageUri = null,
            isAvailable = false,
            isFeatured = false,
            displayOrder = 2,
            createdAtEpochMs = 1,
            updatedAtEpochMs = 1
        )
    )

    private fun theme(
        layoutStyle: LayoutStyle = LayoutStyle.LIST,
        persianDigits: Boolean = false
    ) = ThemeSettings(
        id = 1,
        primaryColorHex = "#0E7C4A",
        accentColorHex = "#14B8A6",
        layoutStyle = layoutStyle,
        showPrices = true,
        persianDigits = persianDigits,
        defaultLocale = "en"
    )

    private fun options(
        localeTag: String = "en",
        darkMode: Boolean = false,
        persianDigits: Boolean = false,
        includeJsonLd: Boolean = true
    ) = HtmlOptions(
        localeTag = localeTag,
        darkMode = darkMode,
        persianDigits = persianDigits,
        includeJsonLd = includeJsonLd
    )

    private fun generate(
        localeTag: String = "en",
        darkMode: Boolean = false,
        persianDigits: Boolean = false,
        includeJsonLd: Boolean = true,
        layoutStyle: LayoutStyle = LayoutStyle.LIST
    ): String = HtmlMenuGenerator.generate(
        business = business(),
        menu = menu(),
        categories = categories(),
        products = products(),
        theme = theme(layoutStyle, persianDigits),
        options = options(localeTag, darkMode, persianDigits, includeJsonLd)
    )

    @Test
    fun `persian locale renders an rtl document with persian labels`() {
        val html = generate(localeTag = "fa")
        assertTrue(html.contains("dir=\"rtl\""))
        assertTrue(html.contains("lang=\"fa\""))
        assertTrue(html.contains("منو"))
        assertTrue(html.contains("تمام‌شده"))
    }

    @Test
    fun `non persian locale renders an ltr document with english labels`() {
        val html = generate(localeTag = "en")
        assertTrue(html.contains("dir=\"ltr\""))
        assertTrue(html.contains("lang=\"en\""))
        assertTrue(html.contains("Sold out"))
    }

    @Test
    fun `title contains menu and business names`() {
        val html = generate()
        assertTrue(html.contains("<title>Summer Menu — Roozan Cafe</title>"))
    }

    @Test
    fun `renders product names and formatted prices`() {
        val html = generate()
        assertTrue(html.contains("Espresso"))
        assertTrue(html.contains("Cheesecake"))
        assertTrue(html.contains("45,000 IRR"))
    }

    @Test
    fun `prices can be rendered with persian digits`() {
        val html = generate(persianDigits = true)
        assertTrue(html.contains("۴۵,۰۰۰ IRR"))
    }

    @Test
    fun `json ld is included only when requested`() {
        val withJsonLd = generate(includeJsonLd = true)
        assertTrue(withJsonLd.contains("application/ld+json"))
        assertTrue(withJsonLd.contains("\"@type\":\"Restaurant\""))
        val withoutJsonLd = generate(includeJsonLd = false)
        assertFalse(withoutJsonLd.contains("application/ld+json"))
    }

    @Test
    fun `document references no external resources`() {
        val html = generate()
        assertFalse(html.contains("<script src="))
        assertFalse(html.contains("rel=\"stylesheet\" href=\"http"))
        assertFalse(html.contains("src=\"http"))
    }

    @Test
    fun `dark and light modes are applied through the data theme attribute`() {
        assertTrue(generate(darkMode = true).contains("data-theme=\"dark\""))
        assertTrue(generate(darkMode = false).contains("data-theme=\"light\""))
    }

    @Test
    fun `featured and sold out products get their badges`() {
        val html = generate()
        assertTrue(html.contains("★"))
        assertTrue(html.contains("badge-featured"))
        assertTrue(html.contains("badge-soldout"))
        assertTrue(html.contains("product sold-out"))
    }

    @Test
    fun `layout style is reflected as a css class`() {
        assertTrue(generate(layoutStyle = LayoutStyle.GRID).contains("layout-grid"))
        assertTrue(generate(layoutStyle = LayoutStyle.CARDS).contains("layout-cards"))
        assertTrue(generate(layoutStyle = LayoutStyle.LIST).contains("layout-list"))
    }

    @Test
    fun `theme colors feed the css custom properties`() {
        val html = generate()
        assertTrue(html.contains("--primary: #0e7c4a"))
        assertTrue(html.contains("--accent: #14b8a6"))
    }

    @Test
    fun `footer links to the project repository`() {
        val html = generate()
        assertTrue(html.contains("https://github.com/Hirad1222/MENUCHI"))
    }
}
