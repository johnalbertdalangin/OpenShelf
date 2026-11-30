package openshelf

import android.content.Context
import org.json.JSONArray
import java.util.Locale

/** History is independent of the result cache. Entries retain their original casing. */
internal class SearchHistory(context: Context) {
    private val prefs = context.getSharedPreferences("search_history", Context.MODE_PRIVATE)
    fun entries(): List<String> = runCatching {
        val rows = JSONArray(prefs.getString("entries", "[]"))
        (0 until rows.length()).map { rows.getString(it) }
    }.getOrDefault(emptyList())
    private fun identity(entry: String) = entry.lowercase(Locale.ROOT)
    private fun save(rows: List<String>) {
        prefs.edit().putString("entries", JSONArray(rows.distinctBy(::identity).take(10)).toString()).apply()
    }
    fun initialize(legacy: List<String>) {
        if (!prefs.contains("entries")) save(legacy)
    }
    fun add(entry: String) = save(listOf(entry) + entries())
    fun remove(entry: String) = save(entries().filterNot { identity(it) == identity(entry) })
    fun rename(old: String, text: String) {
        val replacement = old.substringBefore(':') + ":" + text.trim().take(150)
        if (text.isNotBlank()) save(entries().map { if (identity(it) == identity(old)) replacement else it })
    }
    fun clear() = save(emptyList())
}
