package ir.menuchi.app.export

import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.ThemeSettings

/**
 * Shared fallback values used whenever the (optional) business profile or theme
 * has not been configured yet: exports, previews and APK builds all render a
 * complete menu instead of failing.
 */
object Defaults {

    const val BUSINESS_ROW_ID = 1L
    const val DEFAULT_PRIMARY_HEX = "#0E7C4A"
    const val DEFAULT_ACCENT_HEX = "#4CAF50"

    fun defaultBusiness(): Business = Business(
        id = BUSINESS_ROW_ID,
        name = "",
        logoUri = null,
        description = "",
        phone = "",
        address = "",
        instagram = null,
        telegram = null,
        website = null,
        openingHours = "",
        currencyCode = "IRR",
    )

    fun defaultTheme(): ThemeSettings = ThemeSettings(
        id = BUSINESS_ROW_ID,
        primaryColorHex = DEFAULT_PRIMARY_HEX,
        accentColorHex = DEFAULT_ACCENT_HEX,
        layoutStyle = LayoutStyle.LIST,
        showPrices = true,
        persianDigits = false,
        defaultLocale = "fa",
    )
}
