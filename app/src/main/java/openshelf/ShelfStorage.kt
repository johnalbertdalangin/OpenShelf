package openshelf

import androidx.compose.runtime.*
import kotlinx.coroutines.flow.collect
import ph.edu.openshelf.data.*

@Composable
internal fun ShelfStorage(s: S) {
    LaunchedEffect(s, s.storageAttempt) {
        val dao = s.data.backend.library
        s.storageFailure = ""
        try {
            if (!s.loaded) {
                s.register(s.data.backend.knownBooks())
                val rows = dao.collections().map { row ->
                    val members = dao.collectionItems(row.id).mapNotNull { member ->
                        s.known.find { s.offer(it).let { b -> b.source == member.source && b.editionId == member.editionId && (member.format == null || member.format == b.format) } }
                    }
                    ShelfCollection(row.id.toInt(), row.name, row.description, members.toMutableStateList())
                }
                s.collections.clear()
                s.collections.addAll(rows)
                s.nextCollectionId = (rows.maxOfOrNull { it.id } ?: 0) + 1
                s.loaded = true
            }
            snapshotFlow {
                val rows = s.collections.map { ReadingCollection(it.id.toLong(), it.name, it.description) }
                val members = s.collections.flatMap { c -> c.books.map {
                    val b = s.offer(it)
                    CollectionItem(c.id.toLong(), b.source, b.editionId, b.format)
                } }
                rows to members
            }.collect { (rows, members) -> dao.replaceCollections(rows, members) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            s.storageFailure = "Library storage is unavailable. Check free space and retry."
        }
    }
    val prefs = remember { s.data.context.getSharedPreferences("reader-settings", 0) }
    LaunchedEffect(s) {
        s.speechRate = prefs.getFloat("rate",1f)
        s.lineSpacing = prefs.getFloat("spacing",1.3f)
        s.size = prefs.getInt("size",18).coerceIn(12,30)
        s.contrast = prefs.getBoolean("contrast",false)
        s.wifi = prefs.getBoolean("wifi",true)
        s.theme = prefs.getString("theme","Light") ?: "Light"
        s.readFont = prefs.getString("font","Times New Roman") ?: "Times New Roman"
        s.readTheme = prefs.getString("readerTheme","Sepia") ?: "Sepia"
        snapshotFlow { listOf(s.size,s.contrast,s.wifi,s.theme,s.readFont,s.readTheme,s.speechRate,s.lineSpacing) }.collect {
            prefs.edit().putFloat("rate",s.speechRate).putFloat("spacing",s.lineSpacing).putInt("size",s.size).putBoolean("contrast",s.contrast).putBoolean("wifi",s.wifi)
                .putString("theme",s.theme).putString("font",s.readFont).putString("readerTheme",s.readTheme).apply()
        }
    }
}
