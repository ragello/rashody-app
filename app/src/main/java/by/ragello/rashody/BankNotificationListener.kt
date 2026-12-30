package by.ragello.rashody
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.security.MessageDigest
import java.util.Locale

class BankNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val selectedPackage = getSharedPreferences("bank_notification_settings", MODE_PRIVATE)
            .getString("source_package", null) ?: return
        if (sbn.packageName != selectedPackage) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        val body = listOf(title, text).filter { it.isNotBlank() }.joinToString(" ")
        BankMessageParser.parse(body)?.let { BankQueueStore(applicationContext).add(it) }
    }
}
object BankMessageParser {
    private val expense = Regex("""OPLATA\\s+(\\d+[.,]\\d{2})\\s+BYN.*?DATA\\s+(\\d{2}\\.\\d{2}\\.\\d{4})\\s+(\\d{2}:\\d{2}:\\d{2})(.*)""", RegexOption.IGNORE_CASE)
    private val refund = Regex("""ZACHISLENIE VOZVRATA SREDSTV\\s+(\\d+[.,]\\d{2})\\s+BYN.*?DATA\\s+(\\d{2}\\.\\d{2}\\.\\d{4})\\s+(\\d{2}:\\d{2}:\\d{2})""", RegexOption.IGNORE_CASE)
    private val income = Regex("""ZACHISLENIE ZARABOTNOY PLATY\\s+(\\d+[.,]\\d{2})\\s+BYN.*?DATA\\s+(\\d{2}\\.\\d{2}\\.\\d{4})\\s+(\\d{2}:\\d{2}:\\d{2})""", RegexOption.IGNORE_CASE)
    fun parse(raw: String): BankOperation? {
        val value = raw.uppercase(Locale.ROOT).replace('\\n', ' ')
        val e = expense.find(value); val r = refund.find(value); val inc = income.find(value)
        val type: String; val amount: String; val date: String; val time: String
        var merchant: String? = null
        when {
            e != null -> {
                type = "expense"; amount = e.groupValues[1]; date = e.groupValues[2]; time = e.groupValues[3]
                merchant = Regex("""\\s+([^>]+?)\\s*>""").find(e.groupValues[4])?.groupValues?.get(1)?.trim()
            }
            r != null -> { type = "refund"; amount = r.groupValues[1]; date = r.groupValues[2]; time = r.groupValues[3] }
            inc != null -> { type = "income"; amount = inc.groupValues[1]; date = inc.groupValues[2]; time = inc.groupValues[3] }
            else -> return null
        }
        val canonical = "$type|$amount|$date|$time|" + (merchant ?: "")
        val id = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray()).joinToString("") { "%02x".format(it) }
        return BankOperation(id, type, amount.replace(',', '.'), date, time, merchant)
    }
}
