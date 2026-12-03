package ir.menuchi.core.common

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.floor

object PriceFormatter {

    private const val NO_AMOUNT = "—"
    private const val WHOLE_AMOUNT_PATTERN = "#,##0"
    private const val FRACTIONAL_AMOUNT_PATTERN = "#,##0.##"

    fun format(amount: Double?, currencyCode: String, persianDigits: Boolean): String {
        if (amount == null) return NO_AMOUNT
        val symbols = DecimalFormatSymbols(Locale.US)
        val isWholeAmount = amount == floor(amount) && !amount.isInfinite() && !amount.isNaN()
        val pattern = if (isWholeAmount) WHOLE_AMOUNT_PATTERN else FRACTIONAL_AMOUNT_PATTERN
        val grouped = DecimalFormat(pattern, symbols).format(amount)
        return PersianDigits.convert("$grouped $currencyCode", persianDigits)
    }
}
