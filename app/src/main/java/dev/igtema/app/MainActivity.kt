package dev.igtema.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.Toolbar

/**
 * netflix-linux/src/main.js'teki BrowserWindow'un karşılığı: instagram.com'u
 * tam ekran bir WebView'da açan tek pencere. Netflix sürümünün aksine burada
 * Discord Rich Presence veya Widevine yok — istenen tek şey arka plan teması,
 * bu yüzden kapsam kasıtlı olarak dar tutuldu.
 */
class MainActivity : Activity() {

    companion object {
        private const val HOME_URL = "https://www.instagram.com/"
        private const val REQ_SETTINGS = 100
    }

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val toolbar = findViewById<Toolbar>(R.id.toolbar)
        toolbar.title = getString(R.string.app_name)
        toolbar.inflateMenu(R.menu.main_menu)
        toolbar.setOnMenuItemClickListener { item -> onMenuItem(item) }

        progress = findViewById(R.id.progress)
        webView = findViewById(R.id.webview)
        setUpWebView()

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(HOME_URL)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUpWebView() {
        val s: WebSettings = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        // Instagram masaüstü/mobil web ayrımını User-Agent'a göre yapar; varsayılan
        // WebView UA'sı çoğu zaman tanınır, dokunmuyoruz (netflix-linux'un Chrome
        // taklidi yapma nedeninin aksine, burada Electron damgası yok).
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.setSupportZoom(false)
        s.mediaPlaybackRequiresUserGesture = false

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) android.view.View.VISIBLE else android.view.View.GONE
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                // instagram.com (ve alt alan adları) içeride açılır; her şey dışarıda.
                val host = request.url.host ?: return true
                val isInstagram = host == "instagram.com" || host.endsWith(".instagram.com")
                if (!isInstagram) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, request.url))
                    } catch (e: Exception) {
                        // açacak uygulama yoksa sessizce yok say
                    }
                    return true
                }
                return false
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                applyTheme()
            }
        }
    }

    /** O anki ayarlardan CSS üretir ve preload betiğiyle birlikte tek seferde enjekte eder. */
    private fun applyTheme() {
        val css = WebTheme.buildCss(this)
        webView.evaluateJavascript(WebTheme.bootAndApplyScript(css), null)
    }

    override fun onResume() {
        super.onResume()
        // Ayarlar ekranından dönüldüğünde yeni temayı hemen yansıt.
        if (::webView.isInitialized) applyTheme()
    }

    private fun onMenuItem(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_home -> { webView.loadUrl(HOME_URL); true }
            R.id.action_back -> { if (webView.canGoBack()) webView.goBack(); true }
            R.id.action_forward -> { if (webView.canGoForward()) webView.goForward(); true }
            R.id.action_reload -> { webView.reload(); true }
            R.id.action_settings -> {
                startActivityForResult(Intent(this, SettingsActivity::class.java), REQ_SETTINGS)
                true
            }
            else -> false
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean = true // menü Toolbar.inflateMenu ile dolduruluyor

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_SETTINGS) applyTheme()
    }

    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }
}
