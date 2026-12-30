package by.ragello.rashody

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object BankDiagnosticLog {
    private const val PREFS = "bank_notification_diagnostics"
    private const val KEY = "entries"
    @Synchronized fun add(context: Context, message: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = prefs.getString(KEY, "").orEmpty().lines().filter { it.isNotBlank() }
        val stamp = SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT).format(Date())
        val next = (old + "$stamp | $message").takeLast(120)
        prefs.edit().putString(KEY, next.joinToString("\n")).apply()
    }
    fun read(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
}