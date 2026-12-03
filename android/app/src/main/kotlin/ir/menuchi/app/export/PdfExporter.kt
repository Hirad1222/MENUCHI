package ir.menuchi.app.export

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import ir.menuchi.core.common.PersianDigits
import ir.menuchi.core.common.PriceFormatter
import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings
import java.io.File
import java.io.FileOutputStream

/**
 * Renders a real, paginated A4 menu PDF with android.graphics.pdf.PdfDocument:
 * business header, category sections, product lines with prices, page numbers
 * and a MENUCHI footer on every page.
 */
class PdfExporter {

    fun export(
        menu: Menu,
        business: Business?,
        categories: List<Category>,
        products: List<Product>,
        theme: ThemeSettings,
        currencyCode: String,
        persianDigits: Boolean,
        rtl: Boolean,
        pageLabelFormat: String,
        outOfStockLabel: String,
        target: File,
    ): File {
        val pageWidth = 595f
        val pageHeight = 842f
        val margin = 40f
        val contentWidth = pageWidth - margin * 2f
        val footerBaseline = pageHeight - 24f
        val bottomLimit = footerBaseline - 20f

        val primaryColor = safeColor(theme.primaryColorHex)
        val accentColor = safeColor(theme.accentColorHex)
        val darkColor = Color.rgb(0x1C, 0x1B, 0x1F)
        val grayColor = Color.rgb(0x5A, 0x5A, 0x5A)

        val headerBackground = Paint().apply {
            color = primaryColor
            style = Paint.Style.FILL
        }
        val rulePaint = Paint().apply {
            color = accentColor
            strokeWidth = 1.5f
        }

        fun paint(size: Float, color: Int, bold: Boolean = false): TextPaint = TextPaint().apply {
            isAntiAlias = true
            textSize = size
            this.color = color
            isFakeBoldText = bold
        }

        val businessPaint = paint(20f, Color.WHITE, bold = true)
        val contactPaint = paint(10f, Color.argb(235, 255, 255, 255))
        val menuTitlePaint = paint(17f, darkColor, bold = true)
        val categoryPaint = paint(13.5f, accentColor, bold = true)
        val productPaint = paint(12f, darkColor)
        val pricePaint = paint(11.5f, darkColor)
        val descriptionPaint = paint(10f, grayColor)
        val footerPaint = paint(9f, grayColor)
        val continuationPaint = paint(10f, grayColor, bold = true)

        fun alignLeftOrRight(targetPaint: TextPaint) {
            targetPaint.textAlign = if (rtl) Paint.Align.RIGHT else Paint.Align.LEFT
        }

        fun startX(): Float = if (rtl) pageWidth - margin else margin

        val document = PdfDocument()
        var pageNumber = 0
        var canvas: Canvas? = null
        var page: PdfDocument.Page? = null
        var y = 0f

        fun drawFooter(currentCanvas: Canvas, number: Int) {
            footerPaint.textAlign = Paint.Align.LEFT
            currentCanvas.drawText("MENUCHI", margin, footerBaseline, footerPaint)
            footerPaint.textAlign = Paint.Align.RIGHT
            val label = PersianDigits.convert(pageLabelFormat.format(number), persianDigits)
            currentCanvas.drawText(label, pageWidth - margin, footerBaseline, footerPaint)
        }

        fun startPage(withContinuationHeader: Boolean) {
            pageNumber += 1
            val info = PdfDocument.PageInfo.Builder(
                pageWidth.toInt(),
                pageHeight.toInt(),
                pageNumber,
            ).create()
            page = document.startPage(info)
            canvas = page?.canvas
            y = margin
            if (withContinuationHeader) {
                alignLeftOrRight(continuationPaint)
                canvas?.drawText(menu.name, startX(), y + 10f, continuationPaint)
                y += 24f
            }
        }

        fun finishPage() {
            val currentCanvas = canvas ?: return
            val currentPage = page ?: return
            drawFooter(currentCanvas, pageNumber)
            document.finishPage(currentPage)
        }

        fun ensureSpace(needed: Float) {
            if (canvas != null && y + needed <= bottomLimit) return
            if (canvas != null) finishPage()
            startPage(withContinuationHeader = true)
        }

        fun drawWrapped(text: String, targetPaint: TextPaint, indent: Float): Float {
            if (text.isBlank()) return 0f
            val width = (contentWidth - indent).toInt().coerceAtLeast(1)
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, targetPaint, width)
                .setAlignment(if (rtl) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, 1.15f)
                .setIncludePad(false)
                .build()
            canvas?.save()
            canvas?.translate(margin + indent, y)
            layout.draw(canvas)
            canvas?.restore()
            return layout.height.toFloat()
        }

        fun drawHeader() {
            val headerHeight = 92f
            canvas?.drawRect(0f, 0f, pageWidth, headerHeight, headerBackground)
            alignLeftOrRight(businessPaint)
            val businessName = business?.name?.trim().orEmpty().ifBlank { "MENUCHI" }
            canvas?.drawText(businessName, startX(), 42f, businessPaint)
            val contact = listOfNotNull(
                business?.phone?.trim()?.takeIf { it.isNotEmpty() },
                business?.address?.trim()?.takeIf { it.isNotEmpty() },
                business?.openingHours?.trim()?.takeIf { it.isNotEmpty() },
            ).joinToString("  •  ")
            if (contact.isNotEmpty()) {
                alignLeftOrRight(contactPaint)
                canvas?.drawText(contact.take(110), startX(), 64f, contactPaint)
            }
            y = headerHeight + 22f
            alignLeftOrRight(menuTitlePaint)
            canvas?.drawText(menu.name, startX(), y + 14f, menuTitlePaint)
            y += 30f
        }

        fun drawCategoryHeader(name: String) {
            ensureSpace(34f)
            alignLeftOrRight(categoryPaint)
            canvas?.drawText(name, startX(), y + 13f, categoryPaint)
            val lineY = y + 20f
            canvas?.drawLine(margin, lineY, pageWidth - margin, lineY, rulePaint)
            y += 30f
        }

        fun drawProduct(product: Product) {
            ensureSpace(20f)
            val displayName = if (product.isAvailable) {
                product.name.trim()
            } else {
                "${product.name.trim()} — $outOfStockLabel"
            }
            alignLeftOrRight(productPaint)
            canvas?.drawText(displayName, startX(), y + 12f, productPaint)
            if (theme.showPrices && product.price != null) {
                val formatted = PriceFormatter.format(product.price, currencyCode, persianDigits)
                pricePaint.textAlign = if (rtl) Paint.Align.LEFT else Paint.Align.RIGHT
                canvas?.drawText(formatted, if (rtl) margin else pageWidth - margin, y + 12f, pricePaint)
            }
            y += 18f
            val descriptionHeight = drawWrapped(product.description.trim(), descriptionPaint, 12f)
            y += descriptionHeight + 8f
        }

        try {
            startPage(withContinuationHeader = false)
            drawHeader()
            val orderedCategories = categories.sortedBy { it.displayOrder }
            val orderedProducts = products.sortedBy { it.displayOrder }
            val categorizedIds = orderedCategories.map { it.id }.toSet()
            orderedCategories.forEach { category ->
                val items = orderedProducts.filter { it.categoryId == category.id }
                if (items.isEmpty()) return@forEach
                drawCategoryHeader(category.name)
                items.forEach { drawProduct(it) }
            }
            val uncategorized = orderedProducts.filter {
                it.categoryId == null || it.categoryId !in categorizedIds
            }
            uncategorized.forEach { drawProduct(it) }
        } finally {
            finishPage()
        }

        target.parentFile?.mkdirs()
        FileOutputStream(target).use { stream -> document.writeTo(stream) }
        document.close()
        return target
    }

    private fun safeColor(hex: String): Int {
        return try {
            Color.parseColor(hex)
        } catch (exception: IllegalArgumentException) {
            Color.parseColor("#0E7C4A")
        }
    }
}
