package dev.igtema.app

import android.content.Context
import android.content.SharedPreferences

/** Hazır bir tema: netflix-linux masaüstü uygulamasındaki PRESETS tablosunun aynısı
 *  (accent rengi hariç — bu uygulama yalnızca arka planla ilgileniyor). */
data class Preset(val key: String, val label: String, val color: String)

/** Görünüm ayarlarını tutan tek doğruluk kaynağı: SharedPreferences + sabitler. */
object Prefs {
    private const val FILE = "igtema_prefs"
    private const val KEY_MODE = "bgMode"
    private const val KEY_COLOR = "bgColor"
    private const val KEY_IMAGE_URI = "bgImageUri"
    private const val KEY_DIM = "bgDim"

    const val MODE_DEFAULT = "default"
    const val MODE_COLOR = "color"
    const val MODE_IMAGE = "image"

    const val DEFAULT_COLOR = "#141414"
    const val DEFAULT_DIM = 55

    val HEX_PATTERN: Regex = Regex("^#[0-9A-Fa-f]{6}$")

    val PRESETS: List<Preset> = listOf(
        Preset(MODE_DEFAULT, "Orijinal", DEFAULT_COLOR),
        Preset("amoled", "Siyah", "#000000"),
        Preset("midnight", "Gece Mavisi", "#0B1224"),
        Preset("plum", "Erik", "#170B22"),
        Preset("forest", "Orman", "#0A1510"),
        Preset("ember", "Kor", "#1C0F08"),
    )

    private fun sp(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun mode(context: Context): String = sp(context).getString(KEY_MODE, MODE_DEFAULT) ?: MODE_DEFAULT
    fun color(context: Context): String = sp(context).getString(KEY_COLOR, DEFAULT_COLOR) ?: DEFAULT_COLOR
    fun imageUri(context: Context): String = sp(context).getString(KEY_IMAGE_URI, "") ?: ""
    fun dim(context: Context): Int = sp(context).getInt(KEY_DIM, DEFAULT_DIM)

    fun setMode(context: Context, value: String) {
        sp(context).edit().putString(KEY_MODE, value).apply()
    }

    fun setColor(context: Context, value: String) {
        sp(context).edit().putString(KEY_COLOR, value).apply()
    }

    fun setImageUri(context: Context, value: String) {
        sp(context).edit().putString(KEY_IMAGE_URI, value).apply()
    }

    fun setDim(context: Context, value: Int) {
        sp(context).edit().putInt(KEY_DIM, value.coerceIn(0, 100)).apply()
    }

    fun applyPreset(context: Context, preset: Preset) {
        sp(context).edit()
            .putString(KEY_MODE, if (preset.key == MODE_DEFAULT) MODE_DEFAULT else MODE_COLOR)
            .putString(KEY_COLOR, preset.color)
            .apply()
    }

    fun reset(context: Context) {
        sp(context).edit()
            .putString(KEY_MODE, MODE_DEFAULT)
            .putString(KEY_COLOR, DEFAULT_COLOR)
            .putString(KEY_IMAGE_URI, "")
            .putInt(KEY_DIM, DEFAULT_DIM)
            .apply()
    }
}
