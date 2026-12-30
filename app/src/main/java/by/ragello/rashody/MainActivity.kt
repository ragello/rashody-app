package by.ragello.rashody
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.webkit.WebViewAssetLoader

class MainActivity : Activity() {
    private lateinit var webView: WebView
    private val settings by lazy { getSharedPreferences("bank_notification_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val loader = WebViewAssetLoader.Builder().addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this)).build()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView, request: android.webkit.WebResourceRequest) = loader.shouldInterceptRequest(request.url)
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
            webView.post { webView.evaluateJavascript("window.refreshBankSetup && window.refreshBankSetup()", null) }
        }
    }

    private fun notificationAccessEnabled(): Boolean {
        val enabled = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        val component = android.content.ComponentName(this, BankNotificationListener::class.java).flattenToString()
        return enabled.split(":").any { it.equals(component, ignoreCase = true) }
    }

    private fun selectedBankAppLabel(): String {
        val pkg = settings.getString("source_package", null) ?: return ""
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) { "Выбранное приложение" }
    }

    private fun chooseBankApp() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        if (apps.isEmpty()) {
            Toast.makeText(this, "Не удалось получить список приложений", Toast.LENGTH_LONG).show()
            return
        }
        val labels = apps.map { it.second }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Выбери приложение, от которого приходят банковские SMS/push")
            .setItems(labels) { _, which ->
                val (pkg, label) = apps[which]
                settings.edit().putString("source_package", pkg).apply()
                Toast.makeText(this, "Источник уведомлений: $label", Toast.LENGTH_LONG).show()
                if (::webView.isInitialized) webView.post { webView.evaluateJavascript("window.refreshBankSetup && window.refreshBankSetup()", null) }
            }
            .setNegativeButton("Отмена", null)
            .show()
    }

    inner class BankQueueBridge {
        @JavascriptInterface fun getPendingBankOperations(): String = BankQueueStore(this@MainActivity).pendingJson()
        @JavascriptInterface fun markBankOperationSynced(id: String) { BankQueueStore(this@MainActivity).markSynced(id) }
        @JavascriptInterface fun isNotificationAccessEnabled(): Boolean = notificationAccessEnabled()
        @JavascriptInterface fun getSelectedBankAppLabel(): String = selectedBankAppLabel()
        @JavascriptInterface fun openNotificationSettings() {
            this@MainActivity.runOnUiThread {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            }
        }
        @JavascriptInterface fun chooseBankApp() { this@MainActivity.runOnUiThread { this@MainActivity.chooseBankApp() } }
    }
}
