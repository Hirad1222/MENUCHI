package ir.menuchi.core.designsystem.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontWeight
import ir.menuchi.core.common.PriceFormatter

@Composable
fun PriceText(amount: Double?, currencyCode: String, persianDigits: Boolean) {
    val formatted = remember(amount, currencyCode, persianDigits) {
        PriceFormatter.format(amount, currencyCode, persianDigits)
    }
    Text(
        text = formatted,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
}
