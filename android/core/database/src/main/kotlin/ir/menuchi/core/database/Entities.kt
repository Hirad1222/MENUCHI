package ir.menuchi.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "menus",
    indices = [
        Index(value = ["slug"], unique = true)
    ]
)
data class MenuEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val slug: String,
    val description: String,
    val isActive: Boolean = true,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Entity(
    tableName = "categories",
    foreignKeys = [
        ForeignKey(
            entity = MenuEntity::class,
            parentColumns = ["id"],
            childColumns = ["menuId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["menuId"]),
        Index(value = ["menuId", "name"], unique = true)
    ]
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val menuId: Long,
    val name: String,
    val description: String,
    val displayOrder: Int
)

@Entity(
    tableName = "products",
    foreignKeys = [
        ForeignKey(
            entity = MenuEntity::class,
            parentColumns = ["id"],
            childColumns = ["menuId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["menuId"]),
        Index(value = ["categoryId"]),
        Index(value = ["menuId", "name"])
    ]
)
data class ProductEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val menuId: Long,
    val categoryId: Long?,
    val name: String,
    val description: String,
    val price: Double?,
    val imageUri: String?,
    val isAvailable: Boolean = true,
    val isFeatured: Boolean = false,
    val displayOrder: Int = 0,
    val createdAtEpochMs: Long,
    val updatedAtEpochMs: Long
)

@Entity(tableName = "business")
data class BusinessEntity(
    @PrimaryKey val id: Long = 1,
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

@Entity(tableName = "theme_settings")
data class ThemeSettingsEntity(
    @PrimaryKey val id: Long = 1,
    val primaryColorHex: String,
    val accentColorHex: String,
    val layoutStyle: String,
    val showPrices: Boolean,
    val persianDigits: Boolean,
    val defaultLocale: String
)
