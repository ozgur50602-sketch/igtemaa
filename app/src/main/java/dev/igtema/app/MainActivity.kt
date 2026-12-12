package dev.igtema.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar

/**
 * netflix-linux/src/main.js'teki BrowserWindow'un karşılığı: instagram.com'u
 * tam ekran bir WebView'da açan tek pencere. Alt sekme çubuğu iOS Instagram
 * uygulamasının navigasyon çubuğunu taklit ediyor (ev / ara / oluştur /
 * aktivite / profil) — ama bu yalnızca bizim sarmalayıcımızın kendi kromu,
 * Instagram'ın gerçek arayüzüne dokunmuyor; sekmeler sadece WebView'u ilgili
 * sayfaya yönlendiriyor. Discord Rich Presence veya Widevine yok, kapsam
 * kasıtlı olarak dar tutuldu.
 */
class MainActivity : Activity() {

    companion object {
        private const val HOME_URL = "https://www.instagram.com/"
        private const val EXPLORE_URL = "https://www.instagram.com/explore/"
        private const val REELS_URL = "https://www.instagram.com/reels/"
        private const val ACTIVITY_URL = "https://www.instagram.com/accounts/activity/"
        private const val REQ_SETTINGS = 100

        // Kullanıcı adını bilmediğimiz için profile sabit bir URL ile gidemiyoruz;
        // Instagram'ın kendi web arayüzündeki profil bağlantısını arayıp tıklamak
        // (aria-label="Profile" taşıyan <svg>'nin en yakın <a> atası) en güvenilir yol.
        private const val CLICK_PROFILE_JS = """
(function(){
  function findProfileLink(){
    var svgs = document.querySelectorAll('svg[aria-label]');
    for (var i = 0; i < svgs.length; i++){
      var label = (svgs[i].getAttribute('aria-label') || '').toLowerCase();
      if (label.indexOf('profile') !== -1){
        var a = svgs[i].closest('a');
        if (a) return a;
      }
    }
    return null;
  }
  var link = findProfileLink();
  if (link) { link.click(); return true; }
  return false;
})();
"""
    }

    private lateinit var webView: WebView
    private lateinit var progress: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        progress = findViewById(R.id.progress)
        webView = findViewById(R.id.webview)
        setUpWebView()
        setUpTabBar()

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(HOME_URL)
        }
    }

    private fun setUpTabBar() {
        val tabHome = findViewById<View>(R.id.tabHome)
        val tabSearch = findViewById<View>(R.id.tabSearch)
        val tabCreate = findViewById<View>(R.id.tabCreate)
        val tabActivity = findViewById<View>(R.id.tabActivity)
        val tabProfile = findViewById<View>(R.id.tabProfile)

        tabHome.setOnClickListener { webView.loadUrl(HOME_URL) }
        tabSearch.setOnClickListener { webView.loadUrl(EXPLORE_URL) }
        tabCreate.setOnClickListener { webView.loadUrl(REELS_URL) }
        tabActivity.setOnClickListener { webView.loadUrl(ACTIVITY_URL) }
        tabProfile.setOnClickListener {
            webView.evaluateJavascript(CLICK_PROFILE_JS) { result ->
                // Instagram'ın kendi profil bağlantısı bulunamazsa (ör. sayfa henüz
                // tam yüklenmediyse) en azından ana sayfaya düş, boş ekranda kalma.
                if (result != "true") webView.loadUrl(HOME_URL)
            }
        }
        // Uygulamanın kendi (arka plan) Ayarlar ekranı artık üst menüde değil —
        // iOS tarzı 5 ikonluk sekme çubuğunu bozmamak için profil ikonuna uzun
        // basınca açılıyor.
        tabProfile.setOnLongClickListener {
            startActivityForResult(Intent(this, SettingsActivity::class.java), REQ_SETTINGS)
            true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUpWebView() {
        val s: WebSettings = webView.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.databaseEnabled = true
        // Instagram masaüstü/mobil web ayrımını User-Agent'a göre yapar; varsayılan
        // WebView UA'sı çoğu zaman tanınır, dokunmuyoruz.
        s.loadWithOverviewMode = true
        s.useWideViewPort = true
        s.setSupportZoom(false)
        s.mediaPlaybackRequiresUserGesture = false

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                progress.progress = newProgress
                progress.visibility = if (newProgress in 1..99) View.VISIBLE else View.GONE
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
