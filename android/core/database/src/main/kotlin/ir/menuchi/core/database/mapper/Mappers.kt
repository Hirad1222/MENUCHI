package ir.menuchi.core.database.mapper

import ir.menuchi.core.database.BusinessEntity
import ir.menuchi.core.database.CategoryEntity
import ir.menuchi.core.database.MenuEntity
import ir.menuchi.core.database.ProductEntity
import ir.menuchi.core.database.ThemeSettingsEntity
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings

private const val SINGLE_ROW_ID = 1L

internal fun MenuEntity.toDomain(): Menu = Menu(
    id = id,
    name = name,
    slug = slug,
    description = description,
    isActive = isActive,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

internal fun Menu.toEntity(): MenuEntity = MenuEntity(
    id = id,
    name = name,
    slug = slug,
    description = description,
    isActive = isActive,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

internal fun CategoryEntity.toDomain(): Category = Category(
    id = id,
    menuId = menuId,
    name = name,
    description = description,
    displayOrder = displayOrder
)

internal fun Category.toEntity(): CategoryEntity = CategoryEntity(
    id = id,
    menuId = menuId,
    name = name,
    description = description,
    displayOrder = displayOrder
)

internal fun ProductEntity.toDomain(): Product = Product(
    id = id,
    menuId = menuId,
    categoryId = categoryId,
    name = name,
    description = description,
    price = price,
    imageUri = imageUri,
    isAvailable = isAvailable,
    isFeatured = isFeatured,
    displayOrder = displayOrder,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

internal fun Product.toEntity(): ProductEntity = ProductEntity(
    id = id,
    menuId = menuId,
    categoryId = categoryId,
    name = name,
    description = description,
    price = price,
    imageUri = imageUri,
    isAvailable = isAvailable,
    isFeatured = isFeatured,
    displayOrder = displayOrder,
    createdAtEpochMs = createdAtEpochMs,
    updatedAtEpochMs = updatedAtEpochMs
)

internal fun BusinessEntity.toDomain(): Business = Business(
    id = id,
    name = name,
    logoUri = logoUri,
    description = description,
    phone = phone,
    address = address,
    instagram = instagram,
    telegram = telegram,
    website = website,
    openingHours = openingHours,
    currencyCode = currencyCode
)

internal fun Business.toEntity(): BusinessEntity = BusinessEntity(
    id = SINGLE_ROW_ID,
    name = name,
    logoUri = logoUri,
    description = description,
    phone = phone,
    address = address,
    instagram = instagram,
    telegram = telegram,
    website = website,
    openingHours = openingHours,
    currencyCode = currencyCode
)

internal fun ThemeSettingsEntity.toDomain(): ThemeSettings = ThemeSettings(
    id = id,
    primaryColorHex = primaryColorHex,
    accentColorHex = accentColorHex,
    layoutStyle = LayoutStyle.entries.firstOrNull { it.name == layoutStyle } ?: LayoutStyle.LIST,
    showPrices = showPrices,
    persianDigits = persianDigits,
    defaultLocale = defaultLocale
)

internal fun ThemeSettings.toEntity(): ThemeSettingsEntity = ThemeSettingsEntity(
    id = SINGLE_ROW_ID,
    primaryColorHex = primaryColorHex,
    accentColorHex = accentColorHex,
    layoutStyle = layoutStyle.name,
    showPrices = showPrices,
    persianDigits = persianDigits,
    defaultLocale = defaultLocale
)
