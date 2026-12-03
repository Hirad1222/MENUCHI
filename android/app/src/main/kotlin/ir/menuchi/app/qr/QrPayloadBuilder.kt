package ir.menuchi.app.qr

import ir.menuchi.core.common.PriceFormatter
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product

/**
 * Builds the plain-text payload encoded into the QR code: business summary,
 * menu name and all items grouped by category with their prices.
 */
object QrPayloadBuilder {

    fun build(
        business: Business?,
        menu: Menu,
        categories: List<Category>,
        products: List<Product>,
        currencyCode: String,
        persianDigits: Boolean,
    ): String {
        val builder = StringBuilder()
        builder.appendLine("MENUCHI")
        val businessName = business?.name?.trim().orEmpty()
        builder.appendLine(businessName.ifBlank { menu.name.trim() })
        business?.phone?.trim()?.takeIf { it.isNotEmpty() }?.let { builder.appendLine(it) }
        business?.address?.trim()?.takeIf { it.isNotEmpty() }?.let { builder.appendLine(it) }
        business?.openingHours?.trim()?.takeIf { it.isNotEmpty() }?.let { builder.appendLine(it) }
        builder.appendLine()
        builder.appendLine(menu.name.trim())

        val orderedCategories = categories.sortedBy { it.displayOrder }
        val orderedProducts = products.sortedBy { it.displayOrder }
        val categoryIds = orderedCategories.map { it.id }.toSet()

        orderedCategories.forEach { category ->
            val items = orderedProducts.filter { it.categoryId == category.id }
            if (items.isEmpty()) return@forEach
            builder.appendLine()
            builder.appendLine(category.name.trim())
            items.forEach { product ->
                appendProduct(builder, product, currencyCode, persianDigits)
            }
        }

        val uncategorized = orderedProducts.filter {
            it.categoryId == null || it.categoryId !in categoryIds
        }
        if (uncategorized.isNotEmpty()) {
            builder.appendLine()
            uncategorized.forEach { product ->
                appendProduct(builder, product, currencyCode, persianDigits)
            }
        }

        return builder.toString().trim()
    }

    private fun appendProduct(
        builder: StringBuilder,
        product: Product,
        currencyCode: String,
        persianDigits: Boolean,
    ) {
        builder.append("- ")
        builder.append(product.name.trim())
        if (product.price != null) {
            builder.append(" : ")
            builder.append(PriceFormatter.format(product.price, currencyCode, persianDigits))
        }
        builder.appendLine()
    }
}
