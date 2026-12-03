package ir.menuchi.core.common

import ir.menuchi.core.domain.model.Business
import ir.menuchi.core.domain.model.Category
import ir.menuchi.core.domain.model.LayoutStyle
import ir.menuchi.core.domain.model.Menu
import ir.menuchi.core.domain.model.Product
import ir.menuchi.core.domain.model.ThemeSettings
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

data class HtmlOptions(
    val localeTag: String,
    val darkMode: Boolean,
    val persianDigits: Boolean,
    val includeJsonLd: Boolean = true,
    /**
     * Optional resolver that maps a product image URI to a self-contained image
     * source (usually a `data:` URI). Used by the app so preview, export and
     * APK builds render images without file-system access. When null, the raw
     * URI is used unchanged (e.g. absolute https URLs on the server renderer).
     */
    val imageResolver: ((String) -> String?)? = null
)

object HtmlMenuGenerator {

    private const val REPO_URL = "https://github.com/Hirad1222/MENUCHI"
    private const val DEFAULT_PRIMARY_HEX = "#0e7c4a"
    private const val DEFAULT_ACCENT_HEX = "#14b8a6"

    private data class Labels(
        val menu: String,
        val phone: String,
        val address: String,
        val openingHours: String,
        val featured: String,
        val soldOut: String,
        val uncategorized: String,
        val toggleTheme: String,
        val madeWith: String
    )

    private val faLabels = Labels(
        menu = "منو",
        phone = "تلفن",
        address = "آدرس",
        openingHours = "ساعت کاری",
        featured = "پیشنهاد ویژه",
        soldOut = "تمام‌شده",
        uncategorized = "بدون دسته‌بندی",
        toggleTheme = "تغییر پوسته",
        madeWith = "ساخته‌شده با"
    )

    private val enLabels = Labels(
        menu = "Menu",
        phone = "Phone",
        address = "Address",
        openingHours = "Opening hours",
        featured = "Featured",
        soldOut = "Sold out",
        uncategorized = "Uncategorized",
        toggleTheme = "Toggle theme",
        madeWith = "Made with"
    )

    fun generate(
        business: Business,
        menu: Menu,
        categories: List<Category>,
        products: List<Product>,
        theme: ThemeSettings,
        options: HtmlOptions
    ): String {
        val isPersian = options.localeTag.trim().lowercase().startsWith("fa")
        val lang = if (isPersian) "fa" else "en"
        val dir = if (isPersian) "rtl" else "ltr"
        val themeMode = if (options.darkMode) "dark" else "light"
        val labels = if (isPersian) faLabels else enLabels
        val layoutClass = when (theme.layoutStyle) {
            LayoutStyle.LIST -> "layout-list"
            LayoutStyle.GRID -> "layout-grid"
            LayoutStyle.CARDS -> "layout-cards"
        }
        val primary = safeHex(theme.primaryColorHex, DEFAULT_PRIMARY_HEX)
        val accent = safeHex(theme.accentColorHex, DEFAULT_ACCENT_HEX)
        val orderedCategories = categories.sortedBy { it.displayOrder }
        val knownCategoryIds = categories.map { it.id }.toSet()
        val grouped: Map<Long?, List<Product>> = products.groupBy { product ->
            val categoryId = product.categoryId
            if (categoryId != null && knownCategoryIds.contains(categoryId)) categoryId else null
        }
        val currencyCode = business.currencyCode
        val title = "${menu.name} — ${business.name}"
        val escapedTitle = escapeHtml(title)
        val description = when {
            menu.description.isNotBlank() -> menu.description
            business.description.isNotBlank() -> business.description
            else -> title
        }
        val escapedDescription = escapeHtml(description)
        val jsonLdScript = if (options.includeJsonLd) {
            "<script type=\"application/ld+json\">" +
                buildJsonLd(business, menu, orderedCategories, grouped, theme.showPrices)
                    .toString()
                    .replace("<", "\\u003c") +
                "</script>"
        } else {
            ""
        }

        return """
<!doctype html>
<html dir="$dir" lang="$lang" data-theme="$themeMode">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta name="theme-color" content="$primary">
<title>${escapeHtml(menu.name)} — ${escapeHtml(business.name)}</title>
<meta name="description" content="$escapedDescription">
<meta property="og:title" content="$escapedTitle">
<meta property="og:description" content="$escapedDescription">
<meta property="og:type" content="restaurant.menu">
$jsonLdScript
${css(primary, accent)}
</head>
<body>
<div class="page $layoutClass">
<header class="hero">
  <div class="avatar" aria-hidden="true">${escapeHtml(initialsOf(business.name))}</div>
  <h1 class="business-name">${escapeHtml(business.name)}</h1>
  ${contactBlock(business, labels)}
</header>
<main>
  <section class="menu-header">
    <p class="overline">${escapeHtml(labels.menu)}</p>
    <h2 class="menu-name">${escapeHtml(menu.name)}</h2>
    ${if (menu.description.isNotBlank()) "<p class=\"menu-description\">" + escapeHtml(menu.description) + "</p>" else ""}
  </section>
  ${categorySections(orderedCategories, grouped, currencyCode, theme, options, labels)}
  ${uncategorizedSection(grouped[null].orEmpty(), currencyCode, theme, options, labels)}
  <footer class="footer">
    <p>${escapeHtml(labels.madeWith)} <a href="$REPO_URL" target="_blank" rel="noopener">MENUCHI</a></p>
  </footer>
</main>
</div>
<button id="theme-toggle" type="button" title="${escapeHtml(labels.toggleTheme)}" aria-label="${escapeHtml(labels.toggleTheme)}">◐</button>
$themeToggleScript
</body>
</html>
""".trimIndent()
    }

    private fun css(primary: String, accent: String): String = """
<style>
:root {
  --primary: $primary;
  --accent: $accent;
  --bg: #f4f6f5;
  --surface: #ffffff;
  --text: #1d2420;
  --muted: #5f6d66;
  --border: #dfe6e1;
  --shadow: 0 1px 3px rgba(13, 34, 26, 0.08);
}
html[data-theme="dark"] {
  --bg: #101613;
  --surface: #1b2420;
  --text: #e8ede9;
  --muted: #9daba4;
  --border: #2c3a33;
  --shadow: none;
}
* { box-sizing: border-box; }
html { -webkit-text-size-adjust: 100%; }
body {
  margin: 0;
  background: var(--bg);
  color: var(--text);
  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Tahoma, "Noto Sans", Arial, sans-serif;
  line-height: 1.55;
}
.page { max-width: 760px; margin: 0 auto; padding: 0 16px 64px; }
.hero {
  margin: 0 -16px 8px;
  padding: 32px 16px;
  text-align: center;
  color: #ffffff;
  background: linear-gradient(135deg, var(--primary), var(--accent));
}
.avatar {
  width: 72px;
  height: 72px;
  margin: 0 auto 12px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  border: 2px solid rgba(255, 255, 255, 0.6);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 26px;
  font-weight: 700;
  letter-spacing: 1px;
}
.business-name { margin: 0 0 10px; font-size: 26px; font-weight: 700; }
.contact { display: flex; flex-wrap: wrap; justify-content: center; gap: 2px 20px; font-size: 14px; }
.contact p { margin: 2px 0; }
.contact-label { font-weight: 600; }
.menu-header { text-align: center; padding: 24px 0 8px; }
.overline { margin: 0 0 6px; font-size: 12px; letter-spacing: 2px; text-transform: uppercase; color: var(--muted); }
.menu-name { margin: 0 0 8px; font-size: 24px; font-weight: 700; color: var(--primary); }
.menu-description { margin: 0 auto; max-width: 560px; font-size: 15px; color: var(--muted); }
.category { padding-top: 28px; }
.category-name {
  display: inline-block;
  margin: 0 0 4px;
  font-size: 20px;
  font-weight: 700;
  padding-bottom: 4px;
  border-bottom: 2px solid var(--accent);
}
.category-description { margin: 0 0 14px; font-size: 14px; color: var(--muted); }
.products { display: flex; flex-direction: column; gap: 10px; }
.product {
  background: var(--surface);
  border: 1px solid var(--border);
  border-radius: 16px;
  padding: 14px 16px;
  box-shadow: var(--shadow);
}
.product-head { display: flex; justify-content: space-between; align-items: baseline; gap: 12px; }
.product-name { margin: 0; font-size: 16px; font-weight: 600; }
.price { font-size: 15px; font-weight: 700; color: var(--primary); white-space: nowrap; }
.product-image {
  width: 100%;
  max-height: 300px;
  object-fit: cover;
  border-radius: 12px;
  margin: 2px 0 4px;
  display: block;
}
.product-image-wrap { margin: 4px 0; }
.product-description { margin: 6px 0 0; font-size: 14px; color: var(--muted); }
.product-badges { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 10px; }
.badge { font-size: 12px; font-weight: 600; padding: 2px 10px; border-radius: 999px; }
.badge-featured { background: var(--accent); color: #ffffff; }
.badge-soldout { background: transparent; border: 1px solid #b3261e; color: #b3261e; }
.product.sold-out { opacity: 0.72; }
.product.sold-out .product-name, .product.sold-out .price { text-decoration: line-through; }
.layout-grid .products, .layout-cards .products { display: grid; gap: 12px; }
.layout-grid .products { grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); }
.layout-cards .products { grid-template-columns: repeat(auto-fill, minmax(240px, 1fr)); }
.layout-cards .product { display: flex; flex-direction: column; }
.layout-cards .product-head { display: block; }
.layout-cards .price { display: block; margin-top: 4px; }
.layout-cards .product-description { flex-grow: 1; margin-bottom: 6px; }
.footer {
  margin-top: 40px;
  padding: 20px 0 0;
  border-top: 1px solid var(--border);
  text-align: center;
  font-size: 13px;
  color: var(--muted);
}
.footer a { color: var(--primary); font-weight: 600; text-decoration: none; }
#theme-toggle {
  position: fixed;
  bottom: 16px;
  right: 16px;
  inset-inline-end: 16px;
  width: 44px;
  height: 44px;
  border-radius: 50%;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text);
  font-size: 18px;
  line-height: 1;
  cursor: pointer;
  box-shadow: var(--shadow);
}
#theme-toggle:hover { color: var(--primary); border-color: var(--primary); }
@media (min-width: 640px) {
  .hero { padding: 44px 24px; }
  .products { gap: 12px; }
}
@media print {
  #theme-toggle { display: none; }
  body { background: #ffffff; color: #000000; }
  .hero { background: #ffffff; color: #000000; border-bottom: 1px solid #dddddd; }
  .avatar { border-color: #888888; background: #f1f1f1; color: #000000; }
  .product { break-inside: avoid; box-shadow: none; }
  .menu-name, .category-name, .price, .footer a { color: #000000; }
  .badge-featured { background: #eeeeee; color: #000000; }
}
</style>
""".trimIndent()

    private val themeToggleScript: String = """
<script>
(function () {
  var root = document.documentElement;
  try {
    var saved = localStorage.getItem('menuchi-theme');
    if (saved === 'light' || saved === 'dark') {
      root.setAttribute('data-theme', saved);
    }
  } catch (error) {
    // localStorage can be unavailable in private browsing modes; keep the default theme.
  }
  var toggle = document.getElementById('theme-toggle');
  if (toggle) {
    toggle.addEventListener('click', function () {
      var next = root.getAttribute('data-theme') === 'dark' ? 'light' : 'dark';
      root.setAttribute('data-theme', next);
      try {
        localStorage.setItem('menuchi-theme', next);
      } catch (error) {
        // localStorage can be unavailable in private browsing modes; the toggle still works.
      }
    });
  }
})();
</script>
""".trimIndent()

    private fun contactBlock(business: Business, labels: Labels): String {
        val items = buildString {
            if (business.phone.isNotBlank()) {
                append("<p class=\"contact-item\"><span class=\"contact-label\">")
                append(escapeHtml(labels.phone))
                append(":</span> ")
                append(escapeHtml(business.phone))
                append("</p>")
            }
            if (business.address.isNotBlank()) {
                append("<p class=\"contact-item\"><span class=\"contact-label\">")
                append(escapeHtml(labels.address))
                append(":</span> ")
                append(escapeHtml(business.address))
                append("</p>")
            }
            if (business.openingHours.isNotBlank()) {
                append("<p class=\"contact-item\"><span class=\"contact-label\">")
                append(escapeHtml(labels.openingHours))
                append(":</span> ")
                append(escapeHtml(business.openingHours))
                append("</p>")
            }
        }
        return if (items.isEmpty()) "" else "<div class=\"contact\">$items</div>"
    }

    private fun categorySections(
        categories: List<Category>,
        grouped: Map<Long?, List<Product>>,
        currencyCode: String,
        theme: ThemeSettings,
        options: HtmlOptions,
        labels: Labels
    ): String = buildString {
        for (category in categories) {
            val items = grouped[category.id].orEmpty().sortedWith(
                compareByDescending<Product> { it.isFeatured }
                    .thenBy { it.displayOrder }
                    .thenBy { it.name }
            )
            if (items.isEmpty()) continue
            append("<section class=\"category\">\n")
            append("  <h3 class=\"category-name\">").append(escapeHtml(category.name)).append("</h3>\n")
            if (category.description.isNotBlank()) {
                append("  <p class=\"category-description\">").append(escapeHtml(category.description)).append("</p>\n")
            }
            append("  <div class=\"products\">\n")
            for (product in items) {
                append(productCard(product, currencyCode, theme, options, labels))
            }
            append("  </div>\n")
            append("</section>\n")
        }
    }

    private fun uncategorizedSection(
        products: List<Product>,
        currencyCode: String,
        theme: ThemeSettings,
        options: HtmlOptions,
        labels: Labels
    ): String {
        if (products.isEmpty()) return ""
        val sorted = products.sortedWith(
            compareByDescending<Product> { it.isFeatured }
                .thenBy { it.displayOrder }
                .thenBy { it.name }
        )
        return buildString {
            append("<section class=\"category\">\n")
            append("  <h3 class=\"category-name\">").append(escapeHtml(labels.uncategorized)).append("</h3>\n")
            append("  <div class=\"products\">\n")
            for (product in sorted) {
                append(productCard(product, currencyCode, theme, options, labels))
            }
            append("  </div>\n")
            append("</section>\n")
        }
    }

    private fun productCard(
        product: Product,
        currencyCode: String,
        theme: ThemeSettings,
        options: HtmlOptions,
        labels: Labels
    ): String = buildString {
        val cssClass = if (product.isAvailable) "product" else "product sold-out"
        append("    <article class=\"").append(cssClass).append("\">\n")
        append("      <div class=\"product-head\">\n")
        append("        <h4 class=\"product-name\">").append(escapeHtml(product.name)).append("</h4>\n")
        val price = product.price
        if (theme.showPrices && price != null) {
            append("        <span class=\"price\">")
            append(PriceFormatter.format(price, currencyCode, options.persianDigits))
            append("</span>\n")
        }
        append("      </div>\n")
        val imageUri = product.imageUri
        if (imageUri != null) {
            val imageSource = options.imageResolver?.invoke(imageUri) ?: imageUri
            append("      <div class=\"product-image-wrap\">\n")
            append("        <img class=\"product-image\" src=\"").append(escapeHtml(imageSource))
            append("\" alt=\"").append(escapeHtml(product.name))
            append("\" loading=\"lazy\">\n")
            append("      </div>\n")
        }
        if (product.description.isNotBlank()) {
            append("      <p class=\"product-description\">").append(escapeHtml(product.description)).append("</p>\n")
        }
        append("      <div class=\"product-badges\">\n")
        if (product.isFeatured) {
            append("        <span class=\"badge badge-featured\">★ ").append(escapeHtml(labels.featured)).append("</span>\n")
        }
        if (!product.isAvailable) {
            append("        <span class=\"badge badge-soldout\">").append(escapeHtml(labels.soldOut)).append("</span>\n")
        }
        append("      </div>\n")
        append("    </article>\n")
    }

    private fun buildJsonLd(
        business: Business,
        menu: Menu,
        categories: List<Category>,
        grouped: Map<Long?, List<Product>>,
        showPrices: Boolean
    ): JsonObject {
        val currencyCode = business.currencyCode
        val sections = categories.mapNotNull { category ->
            val items = grouped[category.id].orEmpty()
            if (items.isEmpty()) {
                null
            } else {
                buildJsonObject {
                    put("@type", "MenuSection")
                    put("name", category.name)
                    if (category.description.isNotBlank()) put("description", category.description)
                    put(
                        "hasMenuItem",
                        JsonArray(items.map { product -> menuItem(product, currencyCode, showPrices) })
                    )
                }
            }
        }
        return buildJsonObject {
            put("@context", "https://schema.org")
            put("@type", "Restaurant")
            put("name", business.name)
            if (business.phone.isNotBlank()) put("telephone", business.phone)
            if (business.address.isNotBlank()) {
                put("address", buildJsonObject {
                    put("@type", "PostalAddress")
                    put("streetAddress", business.address)
                })
            }
            put("hasMenu", buildJsonObject {
                put("@type", "Menu")
                put("name", menu.name)
                if (menu.description.isNotBlank()) put("description", menu.description)
                put("hasMenuSection", JsonArray(sections))
            })
        }
    }

    private fun menuItem(product: Product, currencyCode: String, showPrices: Boolean): JsonObject = buildJsonObject {
        put("@type", "MenuItem")
        put("name", product.name)
        if (product.description.isNotBlank()) put("description", product.description)
        val price = product.price
        if (product.isAvailable && showPrices && price != null) {
            put("offers", buildJsonObject {
                put("@type", "Offer")
                put("price", price)
                put("priceCurrency", currencyCode)
            })
        }
    }

    private fun initialsOf(name: String): String {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return "M"
        return words.take(2).joinToString("") { word -> word.first().uppercaseChar().toString() }
    }

    private fun escapeHtml(text: String): String = buildString(text.length) {
        for (char in text) {
            when (char) {
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '&' -> append("&amp;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(char)
            }
        }
    }

    private fun safeHex(value: String, fallback: String): String {
        val body = value.trim().removePrefix("#")
        val isValidLength = body.length == 6 || body.length == 3
        val areValidChars = body.all { char -> char in '0'..'9' || char in 'a'..'f' || char in 'A'..'F' }
        return if (isValidLength && areValidChars) "#${body.lowercase()}" else fallback
    }
}
