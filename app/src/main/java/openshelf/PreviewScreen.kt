package openshelf

import androidx.compose.runtime.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.CancellationException
import ph.edu.openshelf.data.*

@Composable
fun PreviewScreen(s: S) = Page(s,"Shared reading list") {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val preview = s.preview
    if (preview == null) {
        Foot(s.previewError.ifBlank { "This link could not be read." })
        Btn("Back") { s.back() }
        return@Column
    }
    T(preview.name,24,FontWeight.Bold)
    var resolving by remember(preview) { mutableStateOf(true) }
    var attempt by remember(preview) { mutableIntStateOf(0) }
    LaunchedEffect(preview,attempt,s.collectionDownloads.activeId) {
        if (s.collectionDownloads.activeId != null) { resolving = false; return@LaunchedEffect }
        resolving = true
        try {
            for (ref in preview.books) {
                if (s.known.none { s.offer(it).let { b -> b.source == ref.source && b.editionId == ref.editionId } }) {
                    try {
                        val local = localOffers.filter { it.source == ref.source && it.editionId == ref.editionId }
                        if (local.isEmpty()) s.register(s.data.backend.resolve(ref))
                        else { s.data.backend.rememberBooks(local); s.register(local) }
                    } catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { /* The entry stays available for a later retry. */ }
                }
            }
        } finally { resolving = false }
    }
    val members = preview.books.mapNotNull { ref ->
        s.known.firstOrNull { s.offer(it).let { b -> b.source == ref.source && b.editionId == ref.editionId } }
    }
    var savedId by remember(preview) { mutableStateOf<Int?>(null) }
    fun saveList(): ShelfCollection {
        val referenceOf: (Book) -> BookReference = { item -> s.offer(item).let { BookReference(it.source, it.editionId) } }
        val allMembers = readingListMembers(preview.books, members, referenceOf) { ref ->
            BookOffer(ref.source, ref.editionId, "Saved edition (${ref.editionId})", "", "", "",
                "Catalog metadata unavailable").displayBook()
        }
        val matching = s.collections.find { it.id == savedId || it.name.equals(preview.name,true) }
        val collection = matching ?: ShelfCollection(s.nextCollectionId++,preview.name,"",allMembers.toMutableStateList()).also { s.collections.add(it) }
        if (matching != null) matching.books.addAll(missingReadingListMembers(matching.books, allMembers, referenceOf))
        savedId = collection.id
        return collection
    }
    Btn("Save & download books", primary = true, enabled = s.collectionDownloads.activeId == null) {
        val collection = saveList()
        s.collectionDownloads.start(s, collection, preview.books)
    }
    Btn(if (savedId != null) "Saved to collections" else "Save collection only", enabled = savedId == null) { saveList() }
    savedId?.let { CollectionDownloadReport(s, it) }
    Foot("Downloads require internet and source permission. Saving the reading list alone does not download the files.")
    preview.books.forEach { ref ->
        val item = members.find { s.offer(it).let { b -> b.source == ref.source && b.editionId == ref.editionId } }
        if (item == null) Foot("${ref.source} / ${ref.editionId} · " + if (resolving) "Looking up edition…" else "Unavailable")
        else Btn(item.title) { s.sel = item; s.go(Route.Details) }
    }
    if (!resolving && members.size < preview.books.size) Btn("Retry unavailable editions") { attempt++ }
    if (members.size < preview.books.size) Foot("Unresolved books stay in the saved collection. Open it online to look up their details later.")
    }
}
