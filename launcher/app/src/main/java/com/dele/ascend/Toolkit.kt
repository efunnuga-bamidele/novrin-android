package com.dele.ascend

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback

/**
 * One of Dele's offline Steam Field Service tools, bundled as a web page in the app.
 * The pages in assets/steam/kit are the Field Kit app's own (repository field-kit), unchanged.
 */
data class WebTool(val file: String, val icon: String, val title: String)

val STEAM_TOOLKIT = listOf(
    WebTool("kit/sims/etamatic.html", "🔥", "Etamatic S simulator"),
    WebTool("kit/sims/wfm-abe.html", "🔥", "Weishaupt W-FM ABE simulator"),
    WebTool("kit/sims/boiler-eta-3d.html", "🧊", "Boiler + Dreizler burner (3D)"),
    WebTool("kit/sims/boiler-wfm-3d.html", "🧊", "Boiler + W-FM burner (3D)"),
    WebTool("kit/sims/boiler-hmi.html", "🖥", "Boiler HMI simulator"),
    WebTool("kit/tools/wiring.html", "🔌", "Boiler wiring diagrams"),
    WebTool("kit/tools/combustion.html", "♨", "Combustion & boiler calculator"),
    WebTool("kit/tools/troubleshooting.html", "🩺", "Troubleshooting assistant"),
    WebTool("kit/tools/report.html", "📋", "Service report builder"),
    WebTool("kit/index.html", "🧰", "Field Kit"),
    WebTool("kit/tools/electrical.html", "⚡", "Electrical toolkit"),
    WebTool("kit/tools/mechanical.html", "🔧", "Mechanical toolkit"),
    WebTool("kit/tools/hvac.html", "💧", "HVAC psychrometrics"),
    WebTool("kit/tools/materials.html", "🔩", "Material identifier"),
    WebTool("steam_tables.html", "♨", "Steam tables"),
    WebTool("units.html", "📐", "Unit converter"),
    WebTool("site_notes.html", "📷", "Site photo notes"),
)

/** Opens a toolkit page full screen (or beside another app in split screen). */
open class WebToolActivity : ComponentActivity() {
    private var pending: android.webkit.ValueCallback<Array<android.net.Uri>>? = null
    private var photoOut: android.net.Uri? = null
    private val chooserLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        val picked = when {
            r.resultCode != RESULT_OK -> null
            data?.clipData != null -> (0 until data.clipData!!.itemCount).map { data.clipData!!.getItemAt(it).uri }.toTypedArray()
            data?.data != null -> arrayOf(data.data!!)
            photoOut != null -> arrayOf(photoOut!!)
            else -> null
        }
        pending?.onReceiveValue(picked); pending = null
    }
    /** Where a camera photo is written (Pictures/Novrin Site Notes), so it is also kept in your gallery. */
    private fun cameraUri(): android.net.Uri? = runCatching {
        val v = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, "site-" + System.currentTimeMillis() + ".jpg")
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Novrin Site Notes")
        }
        contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)
    }.getOrNull().also { photoOut = it }

    companion object {
        const val EXTRA_FILE = "file"
        fun intent(ctx: Context, file: String) = Intent(ctx, WebToolActivity::class.java)
            .putExtra(EXTRA_FILE, file).addFlags(Intent.FLAG_ACTIVITY_NEW_DOCUMENT or Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val file = intent.getStringExtra(EXTRA_FILE) ?: STEAM_TOOLKIT.first().file
        title = STEAM_TOOLKIT.firstOrNull { it.file == file }?.title ?: "Steam Toolkit"
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            settings.loadWithOverviewMode = true
            settings.useWideViewPort = true
            webViewClient = WebViewClient()
            webChromeClient = object : WebChromeClient() {
                // Lets a tool page take or pick photos (Site photo notes, service reports).
                override fun onShowFileChooser(view: WebView?, callback: android.webkit.ValueCallback<Array<android.net.Uri>>?,
                                               params: FileChooserParams?): Boolean {
                    pending?.onReceiveValue(null)
                    pending = callback
                    val pick = params?.createIntent() ?: return false
                    val chooser = Intent.createChooser(pick, "Add a photo").apply {
                        cameraUri()?.let { out -> putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(
                            Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).putExtra(android.provider.MediaStore.EXTRA_OUTPUT, out)
                                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION))) }
                    }
                    return runCatching { chooserLauncher.launch(chooser); true }.getOrElse { pending = null; false }
                }
            }
        }
        if (this is FloatingWebToolActivity) {
            FloatWin.setup(this)
            setContentView(FloatWin.wrap(this, title.toString(), web) {
                startActivity(WebToolActivity.intent(this, file).setClass(this, WebToolActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); finish() })
        } else {
            // Keep the page clear of the status bar, the navigation bar and the keyboard.
            val frame = android.widget.FrameLayout(this).apply { setBackgroundColor(0xFF3A1207.toInt()); addView(web) }
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(frame) { v, i ->
                val b = i.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout() or
                    androidx.core.view.WindowInsetsCompat.Type.ime())
                v.setPadding(b.left, b.top, b.right, b.bottom)
                androidx.core.view.WindowInsetsCompat.CONSUMED
            }
            window.isNavigationBarContrastEnforced = false
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
            androidx.core.view.WindowCompat.getInsetsController(window, frame).apply { isAppearanceLightStatusBars = false; isAppearanceLightNavigationBars = false }
            setContentView(frame)
        }
        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl("file:///android_asset/steam/$file")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { if (web.canGoBack()) web.goBack() else finish() }
        })
    }
}
