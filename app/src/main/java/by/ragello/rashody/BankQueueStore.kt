package by.ragello.rashody
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class BankOperation(val id: String, val type: String, val amount: String, val date: String, val time: String, val merchant: String?) {
    fun json() = JSONObject().apply {
        put("id", id); put("type", type); put("amount", amount.toDouble()); put("currency", "BYN")
        put("date", date); put("time", time); put("merchant", merchant ?: JSONObject.NULL)
        put("status", if (type == "refund") "refund" else "pending")
    }
}
class BankQueueStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("bank_notification_queue", Context.MODE_PRIVATE)
    private fun prefsContext() = appContext
    @Synchronized fun add(op: BankOperation): Boolean {
        val all = read()
        if ((0 until all.length()).any { all.optJSONObject(it)?.optString("id") == op.id }) {
            BankDiagnosticLog.add(prefsContext(), "Дубликат операции: id уже есть в очереди")
            return false
        }
        all.put(op.json()); prefs.edit().putString("items", all.toString()).apply()
        BankDiagnosticLog.add(prefsContext(), "Операция записана в локальную очередь; всего=${all.length()}")
        return true
    }
    @Synchronized fun pendingJson(): String {
        val result = JSONArray(); val all = read()
        for (i in 0 until all.length()) { val item = all.getJSONObject(i); if (!item.optBoolean("synced", false)) result.put(item) }
        return result.toString()
    }
    @Synchronized fun markSynced(id: String) {
        val all = read()
        for (i in 0 until all.length()) { val item = all.getJSONObject(i); if (item.optString("id") == id) item.put("synced", true) }
        prefs.edit().putString("items", all.toString()).apply()
    }
    private fun read() = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
}
