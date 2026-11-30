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
    var resolving by remember { mutableStateOf(true) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(preview,attempt) {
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
    preview.books.forEach { ref ->
        val item = members.find { s.offer(it).let { b -> b.source == ref.source && b.editionId == ref.editionId } }
        if (item == null) Foot("${ref.source} / ${ref.editionId} · " + if (resolving) "Looking up edition…" else "Unavailable")
        else Btn(item.title) { s.sel = item; s.go(Route.Details) }
    }
    if (!resolving && members.size < preview.books.size) Btn("Retry unavailable editions") { attempt++ }
    var saved by remember(preview) { mutableStateOf(false) }
    Btn(if (saved) "Saved to collections" else "Save available books",enabled = !saved && !resolving && members.isNotEmpty()) {
        val matching = s.collections.find { it.name.equals(preview.name,true) }
        if (matching == null) s.collections.add(ShelfCollection(s.nextCollectionId++,preview.name,"",members.toMutableStateList()))
        else for (book in members) if (matching.books.none { s.sameEdition(it, book) }) matching.books.add(book)
        saved = true
    }
    }
}
