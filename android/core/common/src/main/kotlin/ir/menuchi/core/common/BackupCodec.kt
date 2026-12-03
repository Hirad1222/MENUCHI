package ir.menuchi.core.common

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class BackupPayload(
    val version: Int = 1,
    val exportedAtEpochMs: Long,
    val business: BusinessDto?,
    val menus: List<MenuDto>
)

@Serializable
data class BusinessDto(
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

@Serializable
data class MenuDto(
    val name: String,
    val slug: String,
    val description: String,
    val isActive: Boolean,
    val categories: List<CategoryDto>,
    val products: List<ProductDto>
)

@Serializable
data class CategoryDto(
    val name: String,
    val description: String,
    val displayOrder: Int
)

@Serializable
data class ProductDto(
    val categoryIndex: Int?,
    val name: String,
    val description: String,
    val price: Double?,
    val imageUri: String?,
    val isAvailable: Boolean,
    val isFeatured: Boolean,
    val displayOrder: Int
)

object BackupCodec {

    private val format = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        // Always emit explicit values (including defaults) so backup files are
        // self-describing — the version field must be present in every backup.
        encodeDefaults = true
    }

    fun encode(payload: BackupPayload): String =
        format.encodeToString(BackupPayload.serializer(), payload)

    fun decode(json: String): BackupPayload {
        val payload = format.decodeFromString(BackupPayload.serializer(), json)
        if (payload.version != SUPPORTED_VERSION) {
            throw IllegalArgumentException(
                "Unsupported backup version ${payload.version}; expected $SUPPORTED_VERSION"
            )
        }
        return payload
    }

    private const val SUPPORTED_VERSION = 1
}
