package ir.menuchi.app.util

import ir.menuchi.core.common.PersianDigits
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

object TimeUtils {

    private const val DATE_PATTERN = "yyyy/MM/dd"

    fun formatEpochMs(epochMs: Long, localeTag: String, persianDigits: Boolean = false): String {
        if (epochMs <= 0L) return ""
        val locale = Locale.forLanguageTag(localeTag.ifBlank { "en" })
        val formatter = DateTimeFormatter.ofPattern(DATE_PATTERN, locale)
        val text = Instant.ofEpochMilli(epochMs)
            .atZone(ZoneId.systemDefault())
            .format(formatter)
        return PersianDigits.convert(text, persianDigits)
    }
}
