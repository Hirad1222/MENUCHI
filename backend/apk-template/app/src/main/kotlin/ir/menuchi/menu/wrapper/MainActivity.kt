package ir.menuchi.menu.wrapper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.Configuration
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * MENUCHI menu wrapper: renders the ONE bundled menu for a single business.
 *
 * - No network content, no tracking: everything ships inside assets/.
 * - Light/dark variant is chosen from the system night mode and re-evaluated
 *   automatically when the activity is recreated (e.g. theme change).
 * - Hardware back navigates the WebView history first, then exits.
 *
 * The generated app replaces this file's package/namespace at build time via
 * the Gradle placeholders, so this class never ships under ir.menuchi.menu.wrapper.
 */
class MainActivity : Activity() {

    private var webView: WebView? = null

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val view = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = WebViewClient()
        }
        setContentView(view)
        webView = view
        if (savedInstanceState != null) {
            view.restoreState(savedInstanceState)
        } else {
            view.loadUrl(menuAssetUrl())
        }
    }

    private fun menuAssetUrl(): String {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        return if (night) "file:///android_asset/menu-dark.html" else "file:///android_asset/menu-light.html"
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView?.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        val view = webView
        if (view != null && view.canGoBack()) {
            view.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        webView?.destroy()
        webView = null
        super.onDestroy()
    }
}
