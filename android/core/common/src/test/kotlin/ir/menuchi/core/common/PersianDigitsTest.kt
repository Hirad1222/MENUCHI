package ir.menuchi.core.common

import org.junit.Assert.assertEquals
import org.junit.Test

class PersianDigitsTest {

    @Test
    fun `converts ascii digits to persian digits`() {
        assertEquals("۱۲۰", PersianDigits.convert("120", persian = true))
    }

    @Test
    fun `converts persian digits back to ascii digits`() {
        assertEquals("120", PersianDigits.convert("۱۲۰", persian = false))
    }

    @Test
    fun `converts only digit characters and keeps everything else`() {
        assertEquals("a۱b۲c", PersianDigits.convert("a1b۲c", persian = true))
        assertEquals("a1b2c", PersianDigits.convert("a1b۲c", persian = false))
    }

    @Test
    fun `round trip conversion restores the original digits`() {
        val original = "Phone: 021-12345678, table 42"
        val toPersian = PersianDigits.convert(original, persian = true)
        val backToAscii = PersianDigits.convert(toPersian, persian = false)
        assertEquals(original, backToAscii)
    }
}
