package dev.igtema.app

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.util.Log
import java.io.ByteArrayOutputStream

/**
 * netflix-linux/src/preload.js + main.js'teki tema mantığının WebView karşılığı.
 *
 * Netflix uygulaması Netflix'in tek, iyi bilinen koyu tonunu (#141414) sabit kodlayıp
 * o renkteki DIV'leri işaretliyordu. instagram.com'un güncel CSS'ini bu kutudan canlı
 * inceleme imkânım olmadığı için (ağ erişimi yalnızca paket kayıtları + GitHub'a izin
 * veriyor), rengi sabit kodlamak yerine sayfa ilk yüklendiğinde body'nin GERÇEK zemin
 * rengini örnekleyip referans alıyorum — bu, Instagram ister açık ister koyu temada
 * sunulsun kendi kendine kalibre olur.
 */
object WebTheme {

    private const val TAG = "WebTheme"

    // evaluateJavascript() tek bir binder çağrısında taşınır; büyük bir resmi base64
    // olarak bu kanaldan göndermek pratik bir üst sınır ister.
    private const val MAX_IMAGE_BYTES = 4 * 1024 * 1024 // 4 MB

    private var cachedUriString: String? = null
    private var cachedDataUrl: String? = null

    /**
     * Seçilen resmi `data:` URL'ine çevirir. Aynı Uri art arda istenirse yeniden
     * okuyup kodlamaz (netflix-linux/main.js'teki tek-girdili `img` önbelleğiyle aynı fikir).
     * Resim okunamazsa ya da sınırdan büyükse null döner; çağıran taraf düz renge düşer.
     */
    fun imageDataUrl(context: Context, uriString: String): String? {
        if (uriString.isEmpty()) return null
        if (cachedUriString == uriString) return cachedDataUrl

        val uri = try { Uri.parse(uriString) } catch (e: Exception) { return null }
        val resolver = context.contentResolver
        val mime = resolver.getType(uri) ?: "image/jpeg"

        val bytes: ByteArray? = try {
            resolver.openInputStream(uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > MAX_IMAGE_BYTES) return null // limiti aşınca hemen çık, belleği şişirme
                    out.write(chunk, 0, n)
                }
                out.toByteArray()
            }
        } catch (e: Exception) {
            Log.w(TAG, "resim okunamadı: ${e.message}")
            null
        }
        if (bytes == null) return null

        val dataUrl = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        cachedUriString = uriString
        cachedDataUrl = dataUrl
        return dataUrl
    }

    /** Yeni bir Uri seçildiğinde eski önbelleği geçersiz kılar. */
    fun invalidateImageCache() {
        cachedUriString = null
        cachedDataUrl = null
    }

    /**
     * Mevcut ayarlardan CSS metnini üretir (main.js'teki stylePayload() ile aynı mantık).
     * Mod "default" ise boş döner — bu, Instagram'ı olduğu gibi bırakıp enjekte edilen
     * stil etiketini temizlemek anlamına gelir (bkz. BOOT_JS'teki apply()).
     */
    fun buildCss(context: Context): String {
        val mode = Prefs.mode(context)
        if (mode == Prefs.MODE_DEFAULT) return ""

        val color = Prefs.color(context).let { if (Prefs.HEX_PATTERN.matches(it)) it else Prefs.DEFAULT_COLOR }
        var fill = color
        if (mode == Prefs.MODE_IMAGE) {
            val data = imageDataUrl(context, Prefs.imageUri(context))
            if (data != null) {
                val k = Prefs.dim(context) / 100.0
                fill = "linear-gradient(rgba(0,0,0,$k),rgba(0,0,0,$k)),url(\"$data\") center/cover no-repeat,$color"
            }
            // data null ise (resim seçilmemiş/okunamamış/çok büyük): düz renge düş, hiç CSS'siz kalma.
        }
        return "html{background:$fill!important}" +
            "html body,html [data-igt-bg]{background-color:transparent!important}"
    }

    /**
     * Sayfaya bir kez enjekte edilen, kalıcı betik (preload.js'in WebView karşılığı).
     * Her `onPageFinished`'ta, o anki CSS'i uygulayan çağrıyla BİRLİKTE, TEK bir
     * evaluateJavascript() çağrısında gönderilmelidir — böylece "doğal" rengin
     * örneklenmesi her zaman bizim kendi override'ımızdan önce, garantili sırayla olur.
     */
    const val BOOT_JS = """
(function(){
  if (window.__igt) return;
  var state = {
    native: document.body ? getComputedStyle(document.body).backgroundColor : null,
    style: null,
    debounce: null
  };

  function ensureStyle(){
    if (!state.style){
      state.style = document.createElement('style');
      state.style.id = 'igt-bg-style';
      (document.head || document.documentElement).appendChild(state.style);
    }
    return state.style;
  }

  // Hikaye/gönderi/reels görüntüleyicileri genelde role="dialog" ile açılır;
  // bu uygulama yalnızca zemini değiştirdiği için bu katmanlara dokunmuyoruz.
  function inDialog(el){
    var n = el;
    for (var i = 0; i < 8 && n; i++){
      if (n.getAttribute && n.getAttribute('role') === 'dialog') return true;
      n = n.parentElement;
    }
    return false;
  }

  function walk(el, depth){
    var kids = el.children;
    for (var i = 0; i < kids.length; i++){
      var c = kids[i];
      if (c.tagName === 'DIV' && !inDialog(c)){
        if (getComputedStyle(c).backgroundColor === state.native) c.setAttribute('data-igt-bg', '');
        else c.removeAttribute('data-igt-bg');
      }
      if (depth < 6) walk(c, depth + 1);
    }
  }

  function scan(){
    if (!document.body || state.native === null) return;
    walk(document.body, 0);
  }

  function scheduleScan(){
    if (state.debounce) clearTimeout(state.debounce);
    state.debounce = setTimeout(scan, 400);
  }

  window.__igt = {
    apply: function(css){
      ensureStyle().textContent = css || '';
      if (css) scan();
      else {
        var tagged = document.querySelectorAll('[data-igt-bg]');
        for (var i = 0; i < tagged.length; i++) tagged[i].removeAttribute('data-igt-bg');
      }
    }
  };

  // Instagram bir SPA: akışta yeni gönderiler geldikçe DOM değişir, bu yüzden
  // sürekli (ama kısıklı) yeniden tarama gerekir.
  new MutationObserver(function(){
    if (state.style && state.style.textContent) scheduleScan();
  }).observe(document.documentElement, { childList: true, subtree: true });

  setInterval(function(){
    if (state.style && state.style.textContent) scan();
  }, 2000);
})();
"""

    /** BOOT_JS + apply(css) çağrısını TEK bir script olarak birleştirir (sıra garantisi için). */
    fun bootAndApplyScript(css: String): String {
        val escaped = css.replace("\\", "\\\\").replace("`", "\\`")
        return "$BOOT_JS\nwindow.__igt.apply(`$escaped`);"
    }
}
