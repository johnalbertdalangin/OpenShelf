package openshelf

import androidx.compose.runtime.*
import kotlinx.coroutines.flow.collect
import ph.edu.openshelf.data.*

// A legacy saved file may have lost its catalog offer. This fallback is never download/share eligible.
internal fun DownloadRecord.savedBook() = BookOffer(key.substringBefore(":"),
    key.substringAfter(":").substringBeforeLast(":"), title, "", format, "",
    "Saved edition · Rights information unavailable").displayBook()

@Composable
internal fun ShelfStorage(s: S) {
    LaunchedEffect(s, s.storageAttempt) {
        val dao = s.data.backend.library
        s.storageFailure = ""
        try {
            if (!s.loaded) {
                s.register(s.data.backend.knownBooks())
                s.register(localOffers.filter { it.source == "openstax" || it.source == "standardebooks" })
                val storedDownloads = dao.downloads().map { it.savedBook() }
                val rows = dao.collections().map { row ->
                    val members = dao.collectionItems(row.id).mapNotNull { member ->
                        fun matches(b: BookOffer) = b.source == member.source && b.editionId == member.editionId &&
                            (member.format == null || member.format == b.format)
                        s.known.find { matches(s.offer(it)) }
                            ?: localOffers.find(::matches)?.displayBook()
                            ?: storedDownloads.find { matches(s.offer(it)) }
                            // Keep legacy references even if their catalog metadata and downloaded copy are gone.
                            ?: BookOffer(member.source, member.editionId, "Saved edition (${member.editionId})", "",
                                member.format.orEmpty(), "", "Catalog metadata unavailable").displayBook()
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
                    CollectionItem(c.id.toLong(), b.source, b.editionId, b.format.ifBlank { null })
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
        s.theme = prefs.getString("theme","Light")?.takeIf { it in listOf("System", "Light", "Dark", "Sepia") } ?: "Light"
        s.readFont = prefs.getString("font","Times New Roman") ?: "Times New Roman"
        snapshotFlow { listOf(s.size,s.contrast,s.wifi,s.theme,s.readFont,s.speechRate,s.lineSpacing) }.collect {
            prefs.edit().putFloat("rate",s.speechRate).putFloat("spacing",s.lineSpacing).putInt("size",s.size).putBoolean("contrast",s.contrast).putBoolean("wifi",s.wifi)
                .putString("theme",s.theme).putString("font",s.readFont).remove("readerTheme").apply()
        }
    }
}
