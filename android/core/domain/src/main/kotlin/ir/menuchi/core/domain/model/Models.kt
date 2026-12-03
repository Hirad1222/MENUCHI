package ir.menuchi.core.domain.model

data class Menu(
    val id: Long,
    val name: String,
    val slug: String,
    val description: String,
    val isActive: Boolean,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

data class Category(
    val id: Long,
    val menuId: Long,
    val name: String,
    val description: String,
    val displayOrder: Int
)

data class Product(
    val id: Long,
    val menuId: Long,
    val categoryId: Long?,
    val name: String,
    val description: String,
    val price: Double?,
    val imageUri: String?,
    val isAvailable: Boolean,
    val isFeatured: Boolean,
    val displayOrder: Int,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

data class Business(
    val id: Long,
    val name: String,
    val logoUri: String?,
    val description: String,
    val phone: String,
    val address: String,
    val instagram: String?,
    val telegram: String?,
    val website: String?,
    val openingHours: String,
    val currencyCode: String
)

data class ThemeSettings(
    val id: Long,
    val primaryColorHex: String,
    val accentColorHex: String,
    val layoutStyle: LayoutStyle,
    val showPrices: Boolean,
    val persianDigits: Boolean,
    val defaultLocale: String
)

enum class LayoutStyle { LIST, GRID, CARDS }
