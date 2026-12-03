package ir.menuchi.app.export

import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.room.withTransaction
import ir.menuchi.core.common.BackupCodec
import ir.menuchi.core.common.BackupPayload
import ir.menuchi.core.common.BusinessDto
import ir.menuchi.core.common.CategoryDto
import ir.menuchi.core.common.HtmlMenuGenerator
import ir.menuchi.core.common.HtmlOptions
import ir.menuchi.core.common.MenuDto
import ir.menuchi.core.common.ProductDto
import ir.menuchi.core.database.MenuchiDatabase
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings
import ir.menuchi.core.domain.repository.BusinessRepository
import ir.menuchi.core.domain.repository.CategoryRepository
import ir.menuchi.core.domain.repository.MenuRepository
import ir.menuchi.core.domain.repository.ProductRepository
import ir.menuchi.core.domain.repository.ThemeRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ExportManager(
    private val context: Context,
    private val db: MenuchiDatabase,
    private val menuRepository: MenuRepository,
    private val categoryRepository: CategoryRepository,
    private val productRepository: ProductRepository,
    private val businessRepository: BusinessRepository,
    private val themeRepository: ThemeRepository,
) {

    suspend fun exportHtml(
        menuId: Long,
        localeTag: String,
        darkMode: Boolean,
        persianDigits: Boolean,
    ): File = withContext(Dispatchers.IO) {
        val menu = menuRepository.getMenu(menuId) ?: error("Menu $menuId was not found")
        val business = businessRepository.getBusiness() ?: defaultBusiness()
        val categories = categoryRepository.observeCategories(menuId).first()
        val products = productRepository.observeProducts(menuId, "").first()
        val theme = themeRepository.getTheme() ?: defaultTheme()
        val options = HtmlOptions(
            localeTag = localeTag,
            darkMode = darkMode,
            persianDigits = persianDigits,
        )
        val html = HtmlMenuGenerator.generate(business, menu, categories, products, theme, options)
        val directory = outputDir()
        val file = File(directory, "${menu.slug}-${fileTimestamp()}.html")
        file.writeText(html, Charsets.UTF_8)
        file
    }

    suspend fun exportPdf(
        menuId: Long,
        localeTag: String,
        persianDigits: Boolean,
        pageLabelFormat: String,
        outOfStockLabel: String,
    ): File = withContext(Dispatchers.IO) {
        val menu = menuRepository.getMenu(menuId) ?: error("Menu $menuId was not found")
        val business = businessRepository.getBusiness()
        val categories = categoryRepository.observeCategories(menuId).first()
        val products = productRepository.observeProducts(menuId, "").first()
        val theme = themeRepository.getTheme() ?: defaultTheme()
        val currencyCode = business?.currencyCode?.takeIf { it.isNotBlank() }
            ?: defaultBusiness().currencyCode
        val directory = outputDir()
        val target = File(directory, "${menu.slug}-${fileTimestamp()}.pdf")
        PdfExporter().export(
            menu = menu,
            business = business,
            categories = categories,
            products = products,
            theme = theme,
            currencyCode = currencyCode,
            persianDigits = persianDigits,
            rtl = localeTag == "fa",
            pageLabelFormat = pageLabelFormat,
            outOfStockLabel = outOfStockLabel,
            target = target,
        )
        target
    }

    suspend fun exportBackup(): File = withContext(Dispatchers.IO) {
        val business = businessRepository.getBusiness()
        val menus = menuRepository.observeMenus().first()
        val categoriesByMenu = menus.associate { menu ->
            menu.id to categoryRepository.observeCategories(menu.id).first()
        }
        val productsByMenu = menus.associate { menu ->
            menu.id to productRepository.observeProducts(menu.id, "").first()
        }
        val payload = buildBackupPayload(business, menus, categoriesByMenu, productsByMenu)
        val directory = outputDir()
        val file = File(directory, "menuchi-backup-${fileTimestamp()}.json")
        file.writeText(BackupCodec.encode(payload), Charsets.UTF_8)
        file
    }

    /**
     * Reads a MENUCHI JSON backup from [uri], replaces all current data with it and
     * returns the number of restored menus. Runs inside a single database transaction.
     */
    suspend fun restoreBackup(uri: Uri): Int = withContext(Dispatchers.IO) {
        val json = context.contentResolver.openInputStream(uri)
            ?.bufferedReader(Charsets.UTF_8)
            ?.use { reader -> reader.readText() }
            ?: error("Could not read the backup file")
        val payload = BackupCodec.decode(json)
        require(payload.version == BACKUP_VERSION) { "Unsupported backup version: ${payload.version}" }

        db.withTransaction {
            menuRepository.observeMenus().first().forEach { menu ->
                menuRepository.deleteMenu(menu.id)
            }
            payload.business?.let { dto ->
                businessRepository.saveBusiness(
                    Business(
                        id = BUSINESS_ROW_ID,
                        name = dto.name,
                        logoUri = dto.logoUri,
                        description = dto.description,
                        phone = dto.phone,
                        address = dto.address,
                        instagram = dto.instagram,
                        telegram = dto.telegram,
                        website = dto.website,
                        openingHours = dto.openingHours,
                        currencyCode = dto.currencyCode,
                    ),
                )
            }
            payload.menus.forEach { menuDto ->
                val newMenuId = menuRepository.createMenu(menuDto.name, menuDto.description)
                val created = menuRepository.getMenu(newMenuId)
                if (created != null) {
                    menuRepository.updateMenu(created.copy(isActive = menuDto.isActive))
                }
                val categoryIds = menuDto.categories.map { categoryDto ->
                    categoryRepository.createCategory(
                        menuId = newMenuId,
                        name = categoryDto.name,
                        description = categoryDto.description,
                        displayOrder = categoryDto.displayOrder,
                    )
                }
                menuDto.products.forEach { productDto ->
                    val newProductId = productRepository.createProduct(
                        Product(
                            id = 0,
                            menuId = newMenuId,
                            categoryId = productDto.categoryIndex
                                ?.takeIf { it in categoryIds.indices }
                                ?.let { categoryIds[it] },
                            name = productDto.name,
                            description = productDto.description,
                            price = productDto.price,
                            imageUri = productDto.imageUri,
                            isAvailable = productDto.isAvailable,
                            isFeatured = productDto.isFeatured,
                            displayOrder = productDto.displayOrder,
                            createdAtEpochMs = System.currentTimeMillis(),
                            updatedAtEpochMs = System.currentTimeMillis(),
                        ),
                    )
                    newProductId
                }
            }
        }
        payload.menus.size
    }

    private fun outputDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: File(context.filesDir, "documents")
        return File(base, "menuchi").apply { mkdirs() }
    }

    private fun fileTimestamp(): String {
        return SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    }

    private fun defaultBusiness(): Business = Business(
        id = BUSINESS_ROW_ID,
        name = "",
        logoUri = null,
        description = "",
        phone = "",
        address = "",
        instagram = null,
        telegram = null,
        website = null,
        openingHours = "",
        currencyCode = "IRR",
    )

    private fun defaultTheme(): ThemeSettings = ThemeSettings(
        id = BUSINESS_ROW_ID,
        primaryColorHex = "#0E7C4A",
        accentColorHex = "#4CAF50",
        layoutStyle = LayoutStyle.LIST,
        showPrices = true,
        persianDigits = false,
        defaultLocale = "fa",
    )

    companion object {

        const val BACKUP_VERSION = 1
        const val BUSINESS_ROW_ID = 1L

        /**
         * Pure mapping from domain data to [BackupPayload]. Products are assigned a
         * `categoryIndex` that points at their category inside the sorted category
         * list of their own menu; products without a category keep `null`.
         */
        fun buildBackupPayload(
            business: Business?,
            menus: List<Menu>,
            categoriesByMenu: Map<Long, List<Category>>,
            productsByMenu: Map<Long, List<Product>>,
        ): BackupPayload {
            return BackupPayload(
                version = BACKUP_VERSION,
                exportedAtEpochMs = System.currentTimeMillis(),
                business = business?.let { value ->
                    BusinessDto(
                        name = value.name,
                        logoUri = value.logoUri,
                        description = value.description,
                        phone = value.phone,
                        address = value.address,
                        instagram = value.instagram,
                        telegram = value.telegram,
                        website = value.website,
                        openingHours = value.openingHours,
                        currencyCode = value.currencyCode,
                    )
                },
                menus = menus.map { menu ->
                    val categories = categoriesByMenu[menu.id].orEmpty().sortedBy { it.displayOrder }
                    val products = productsByMenu[menu.id].orEmpty().sortedBy { it.displayOrder }
                    MenuDto(
                        name = menu.name,
                        slug = menu.slug,
                        description = menu.description,
                        isActive = menu.isActive,
                        categories = categories.map { category ->
                            CategoryDto(
                                name = category.name,
                                description = category.description,
                                displayOrder = category.displayOrder,
                            )
                        },
                        products = products.map { product ->
                            ProductDto(
                                categoryIndex = product.categoryId
                                    ?.let { categoryId ->
                                        categories.indexOfFirst { it.id == categoryId }
                                    }
                                    ?.takeIf { it >= 0 },
                                name = product.name,
                                description = product.description,
                                price = product.price,
                                imageUri = product.imageUri,
                                isAvailable = product.isAvailable,
                                isFeatured = product.isFeatured,
                                displayOrder = product.displayOrder,
                            )
                        },
                    )
                },
            )
        }
    }
}
