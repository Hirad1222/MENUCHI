package ir.menuchi.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PriceFormatterTest {

    @Test
    fun `null amount renders an em dash`() {
        assertEquals("—", PriceFormatter.format(null, "IRR", persianDigits = false))
    }

    @Test
    fun `groups thousands and appends the currency code`() {
        val result = PriceFormatter.format(1234567.0, "IRR", persianDigits = false)
        assertTrue("expected grouping in '$result'", result.contains("1,234,567"))
        assertTrue("expected currency code in '$result'", result.contains("IRR"))
        assertEquals("1,234,567 IRR", result)
    }

    @Test
    fun `persian digits replace ascii digits when requested`() {
        val result = PriceFormatter.format(1234567.0, "IRR", persianDigits = true)
        assertTrue("expected currency code in '$result'", result.contains("IRR"))
        assertTrue(
            "expected persian digits in '$result'",
            result.any { char -> char in '۰'..'۹' }
        )
        assertEquals("۱,۲۳۴,۵۶۷ IRR", result)
    }

    @Test
    fun `fractional amounts keep two decimals at most`() {
        assertEquals("1,234.5 IRR", PriceFormatter.format(1234.5, "IRR", persianDigits = false))
        assertEquals("1,234.25 IRR", PriceFormatter.format(1234.25, "IRR", persianDigits = false))
    }
}
