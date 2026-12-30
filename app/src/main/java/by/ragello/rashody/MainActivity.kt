package by.ragello.rashody

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.util.Base64
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewAssetLoader

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private val settings by lazy { getSharedPreferences("bank_notification_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(245, 243, 255)
        window.navigationBarColor = Color.rgb(245, 243, 255)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 243, 255))
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            setBackgroundColor(Color.rgb(245, 243, 255))
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest) =
                    loader.shouldInterceptRequest(request.url)
                override fun onPageFinished(view: WebView, url: String) {
                    super.onPageFinished(view, url)
                    BankDiagnosticLog.add(applicationContext, "Интерфейс приложения загружен")
                    view.evaluateJavascript("window.refreshBankData && window.refreshBankData()", null)
                }
            }
            addJavascriptInterface(BankQueueBridge(), "BankQueue")
            loadUrl("https://appassets.androidplatform.net/assets/index.html")
        }
        root.addView(webView, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.post { webView.evaluateJavascript("window.refreshBankData && window.refreshBankData()", null) }
        }
    }

    private fun notificationAccessEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val component = android.content.ComponentName(this, BankNotificationListener::class.java).flattenToString()
        return enabled.split(":").any { it.equals(component, ignoreCase = true) }
    }

    private fun selectedBankPackage(): String = settings.getString("source_package", null).orEmpty()

    private fun selectedBankAppLabel(): String {
        val pkg = selectedBankPackage()
        if (pkg.isBlank()) return ""
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { "" }
    }

    private fun drawableAsBase64(drawable: android.graphics.drawable.Drawable): String {
        val bitmap = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        val stream = java.io.ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        bitmap.recycle()
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private fun selectedBankAppIcon(): String {
        val pkg = selectedBankPackage()
        if (pkg.isBlank()) return ""
        return try {
            drawableAsBase64(packageManager.getApplicationIcon(pkg))
        } catch (_: Exception) { "" }
    }

    private fun chooseBankApp() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0)
            .distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        if (apps.isEmpty()) {
            Toast.makeText(this, "Не удалось получить список приложений", Toast.LENGTH_LONG).show()
            return
        }
        val adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(position: Int) = apps[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView as? LinearLayout ?: LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(18, 10, 18, 10)
                    addView(ImageView(this@MainActivity).apply {
                        tag = "app_icon"
                        layoutParams = LinearLayout.LayoutParams(44, 44).apply { rightMargin = 15 }
                    })
                    addView(TextView(this@MainActivity).apply {
                        tag = "app_label"
                        textSize = 16f
                        setTextColor(Color.rgb(40, 36, 58))
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                val info = apps[position]
                (row.findViewWithTag<ImageView>("app_icon")).setImageDrawable(info.loadIcon(packageManager))
                row.findViewWithTag<TextView>("app_label").text = info.loadLabel(packageManager)
                return row
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Выбери приложение, от которого приходят банковские уведомления")
            .setAdapter(adapter) { _, which ->
                val info = apps[which]
                val pkg = info.activityInfo.packageName
                val label = info.loadLabel(packageManager).toString()
                settings.edit().putString("source_package", pkg).apply()
                Toast.makeText(this, "Источник уведомлений: $label", Toast.LENGTH_LONG).show()
                if (::webView.isInitialized) webView.post {
                    webView.evaluateJavascript("window.refreshBankSetup && window.refreshBankSetup()", null)
                }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    inner class BankQueueBridge {
        @JavascriptInterface fun getPendingBankOperations(): String = BankQueueStore(this@MainActivity).pendingJson()
        @JavascriptInterface fun getDiagnosticLog(): String = BankDiagnosticLog.read(this@MainActivity)
        @JavascriptInterface fun logDiagnostic(message: String) { BankDiagnosticLog.add(this@MainActivity, message.take(240)) }
        @JavascriptInterface fun markBankOperationSynced(id: String) { BankQueueStore(this@MainActivity).markSynced(id) }
        @JavascriptInterface fun isNotificationAccessEnabled(): Boolean = notificationAccessEnabled()
        @JavascriptInterface fun getSelectedBankAppLabel(): String = selectedBankAppLabel()
        @JavascriptInterface fun getSelectedBankAppIcon(): String = selectedBankAppIcon()
        @JavascriptInterface fun openNotificationSettings() {
            this@MainActivity.runOnUiThread {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        @JavascriptInterface fun chooseBankApp() {
            this@MainActivity.runOnUiThread { this@MainActivity.chooseBankApp() }
        }
    }
}
