package dev.igtema.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/**
 * iOS Ayarlar uygulamasının görsel diline (gruplu beyaz kartlar, chevron'lu satırlar,
 * mavi onay işareti) sadık, push edilmiş bir alt ekran. Yalnızca arka plan temasını
 * (Prefs.bgMode/bgColor/bgImageUri/bgDim) düzenler — Instagram'ın kendi arayüzüne dokunmaz.
 * MainActivity her dönüşte (onActivityResult) temayı yeniden uygular, bu yüzden burada
 * canlı WebView önizlemesi yok; her değişiklik doğrudan Prefs'e yazılır.
 */
class SettingsActivity : Activity() {

    companion object {
        private const val REQ_PICK_IMAGE = 200
    }

    private lateinit var btnBack: View
    private lateinit var rowModeDefault: View
    private lateinit var checkModeDefault: ImageView
    private lateinit var rowModeColor: View
    private lateinit var checkModeColor: ImageView
    private lateinit var rowModeImage: View
    private lateinit var checkModeImage: ImageView
    private lateinit var colorSection: View
    private lateinit var swatchRow: LinearLayout
    private lateinit var hexInput: EditText
    private lateinit var imageSection: View
    private lateinit var rowPickImage: View
    private lateinit var imageNameLabel: TextView
    private lateinit var dimValueLabel: TextView
    private lateinit var dimSeek: SeekBar
    private lateinit var rowReset: View

    private var suppressHexWatcher = false
    private val swatchViews = mutableListOf<Pair<Preset, View>>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        btnBack = findViewById(R.id.btnBack)
        rowModeDefault = findViewById(R.id.rowModeDefault)
        checkModeDefault = findViewById(R.id.checkModeDefault)
        rowModeColor = findViewById(R.id.rowModeColor)
        checkModeColor = findViewById(R.id.checkModeColor)
        rowModeImage = findViewById(R.id.rowModeImage)
        checkModeImage = findViewById(R.id.checkModeImage)
        colorSection = findViewById(R.id.colorSection)
        swatchRow = findViewById(R.id.swatchRow)
        hexInput = findViewById(R.id.hexInput)
        imageSection = findViewById(R.id.imageSection)
        rowPickImage = findViewById(R.id.rowPickImage)
        imageNameLabel = findViewById(R.id.imageNameLabel)
        dimValueLabel = findViewById(R.id.dimValueLabel)
        dimSeek = findViewById(R.id.dimSeek)
        rowReset = findViewById(R.id.rowReset)

        btnBack.setOnClickListener { finish() }

        rowModeDefault.setOnClickListener {
            Prefs.setMode(this, Prefs.MODE_DEFAULT)
            refreshUI()
        }
        rowModeColor.setOnClickListener {
            Prefs.setMode(this, Prefs.MODE_COLOR)
            refreshUI()
        }
        rowModeImage.setOnClickListener {
            Prefs.setMode(this, Prefs.MODE_IMAGE)
            refreshUI()
        }

        hexInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (suppressHexWatcher) return
                val text = s?.toString().orEmpty()
                // Tam 7 karakterlik geçerli bir hex yazılır yazılmaz anında kaydet; yarım
                // girişte (ör. "#14") henüz kaydetme — odak kaybında geçerliyse öyle kalır,
                // değilse eski değere geri alınır (bkz. setOnFocusChangeListener).
                if (Prefs.HEX_PATTERN.matches(text)) {
                    Prefs.setColor(this@SettingsActivity, text)
                    Prefs.setMode(this@SettingsActivity, Prefs.MODE_COLOR)
                    checkModeDefault.visibility = View.INVISIBLE
                    checkModeColor.visibility = View.VISIBLE
                    checkModeImage.visibility = View.INVISIBLE
                    updateSwatchSelection()
                }
            }
        })
        hexInput.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                val text = hexInput.text?.toString().orEmpty()
                if (text.isNotEmpty() && !Prefs.HEX_PATTERN.matches(text)) {
                    Toast.makeText(this, getString(R.string.toast_invalid_hex), Toast.LENGTH_SHORT).show()
                    setHexText(Prefs.color(this))
                }
            }
        }

        rowPickImage.setOnClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "image/*"
                addCategory(Intent.CATEGORY_OPENABLE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                startActivityForResult(intent, REQ_PICK_IMAGE)
            } catch (e: Exception) {
                // açacak bir belge seçici yoksa sessizce yok say (MainActivity'deki dış
                // link davranışıyla aynı felsefe)
            }
        }

        rowReset.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle(getString(R.string.confirm_reset_title))
                .setMessage(getString(R.string.row_reset))
                .setPositiveButton(getString(R.string.confirm_reset_title)) { _, _ ->
                    Prefs.reset(this)
                    WebTheme.invalidateImageCache()
                    refreshUI()
                    Toast.makeText(this, getString(R.string.toast_reset_done), Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(getString(R.string.action_cancel), null)
                .show()
        }

        dimSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                dimValueLabel.text = "$progress%"
                if (fromUser) Prefs.setDim(this@SettingsActivity, progress)
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        buildSwatches()
        refreshUI()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_IMAGE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return

        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // bazı sağlayıcılar kalıcı izni desteklemez; bu oturumda yine de okunabilir
        }

        // Aynı çağrıda hem doğrulama hem önbelleğe alma: WebTheme.imageDataUrl 4 MB sınırını
        // aşan ya da okunamayan resimlerde null döner — bu durumda Prefs'e hiç yazmıyoruz,
        // böylece eski (geçerli) seçim bozulmadan kalır.
        WebTheme.invalidateImageCache()
        val dataUrl = WebTheme.imageDataUrl(this, uri.toString())
        if (dataUrl == null) {
            Toast.makeText(this, getString(R.string.toast_image_too_large), Toast.LENGTH_LONG).show()
            return
        }

        Prefs.setImageUri(this, uri.toString())
        Prefs.setMode(this, Prefs.MODE_IMAGE)
        refreshUI()
    }

    /** Prefs.PRESETS'ten yuvarlak renk örnekleri üretir; seçili olanın mavi halkasını updateSwatchSelection çizer. */
    private fun buildSwatches() {
        swatchRow.removeAllViews()
        swatchViews.clear()
        val size = dp(44)
        for (preset in Prefs.PRESETS) {
            val v = View(this)
            val lp = LinearLayout.LayoutParams(size, size)
            lp.marginEnd = dp(10)
            v.layoutParams = lp
            v.setOnClickListener {
                Prefs.applyPreset(this, preset)
                refreshUI()
            }
            swatchRow.addView(v)
            swatchViews.add(preset to v)
        }
        updateSwatchSelection()
    }

    private fun updateSwatchSelection() {
        val mode = Prefs.mode(this)
        val color = Prefs.color(this)
        for ((preset, v) in swatchViews) {
            val selected = if (preset.key == Prefs.MODE_DEFAULT) {
                mode == Prefs.MODE_DEFAULT
            } else {
                mode == Prefs.MODE_COLOR && color.equals(preset.color, ignoreCase = true)
            }
            val d = GradientDrawable()
            d.shape = GradientDrawable.OVAL
            d.setColor(Color.parseColor(preset.color))
            if (selected) d.setStroke(dp(3), getColor(R.color.ios_blue))
            v.background = d
        }
    }

    private fun refreshUI() {
        val mode = Prefs.mode(this)
        checkModeDefault.visibility = if (mode == Prefs.MODE_DEFAULT) View.VISIBLE else View.INVISIBLE
        checkModeColor.visibility = if (mode == Prefs.MODE_COLOR) View.VISIBLE else View.INVISIBLE
        checkModeImage.visibility = if (mode == Prefs.MODE_IMAGE) View.VISIBLE else View.INVISIBLE

        colorSection.visibility = if (mode == Prefs.MODE_COLOR) View.VISIBLE else View.GONE
        imageSection.visibility = if (mode == Prefs.MODE_IMAGE) View.VISIBLE else View.GONE

        setHexText(Prefs.color(this))
        updateSwatchSelection()

        val uriString = Prefs.imageUri(this)
        imageNameLabel.text = if (uriString.isEmpty()) getString(R.string.row_no_image) else displayNameFor(uriString)

        val dim = Prefs.dim(this)
        dimSeek.progress = dim
        dimValueLabel.text = "$dim%"
    }

    private fun setHexText(value: String) {
        suppressHexWatcher = true
        hexInput.setText(value)
        hexInput.setSelection(hexInput.text?.length ?: 0)
        suppressHexWatcher = false
    }

    /** content:// Uri'sinin görünen dosya adını okur; bulunamazsa son yol parçasına düşer. */
    private fun displayNameFor(uriString: String): String {
        val fallback = uriString.substringAfterLast('/')
        return try {
            val uri = Uri.parse(uriString)
            contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else fallback
            } ?: fallback
        } catch (e: Exception) {
            fallback
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
