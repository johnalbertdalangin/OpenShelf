package openshelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ph.edu.openshelf.data.Bookmark

/** One controller per open book. Database rows remain the source of truth. */
internal class ReaderBookmarks(private val s: S, private val key: String, private val pdf: Boolean) {
    private val dao = s.data.backend.library
    var rows by mutableStateOf(emptyList<Bookmark>()); private set
    var busy by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    var error by mutableStateOf(""); private set
    var undo by mutableStateOf<Bookmark?>(null); private set
    fun location(n: Int) = "${if (pdf) "Page" else "Chapter"} ${n + 1}"
    fun label(mark: Bookmark): String {
        val n = mark.locator.toIntOrNull() ?: return mark.label
        return if (mark.label.isBlank() || mark.label == "Page ${n + 1}" || mark.label == "Chapter ${n + 1}") location(n) else mark.label
    }
    suspend fun load() {
        busy = true
        try { rows = dao.bookmarks(key); loaded = true; error = "" }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Bookmarks could not be loaded. Try again." }
        finally { busy = false }
    }
    fun reload() { if (!busy) s.scope.launch { load() } }
    private fun change(action: suspend () -> Unit) {
        if (busy || !loaded) return
        busy = true; error = ""
        s.scope.launch {
            try { action(); rows = dao.bookmarks(key) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Bookmark change could not be saved. Try again." }
            finally { busy = false }
        }
    }
    fun toggle(n: Int) {
        val existing = rows.firstOrNull { it.locator == n.toString() }
        if (existing != null) remove(existing)
        else change { dao.addBookmark(Bookmark(bookKey = key, locator = n.toString(), label = location(n))); undo = null }
    }
    fun remove(mark: Bookmark) = change { dao.deleteBookmark(mark.id); undo = mark }
    fun restore() {
        val mark = undo ?: return
        change { dao.addBookmark(mark.copy(id = 0)); undo = null }
    }
    fun rename(mark: Bookmark, name: String) = change { dao.renameBookmark(mark.id, name.trim().take(100).ifBlank { location(mark.locator.toIntOrNull() ?: 0) }) }
}

@Composable
internal fun BookmarkQuickAction(marks: ReaderBookmarks, current: Int) {
    val p = LocalPal.current
    val saved = marks.rows.any { it.locator == current.toString() }
    Box(Modifier.size(48.dp).clip(CircleShape)
        .background(if (saved) p.accent else p.card)
        .clickable(enabled = marks.loaded && !marks.busy, role = Role.Button) { marks.toggle(current) }
        .semantics { contentDescription = if (saved) "Remove bookmark" else "Save bookmark" }, contentAlignment = Alignment.Center) {
        AppIcon(if (saved) NavIcon.Check else NavIcon.Bookmark, if (saved) p.accentContent else p.accent, Modifier.size(24.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BookmarkSheet(marks: ReaderBookmarks, count: Int, current: Int, close: () -> Unit, jump: (Int) -> Unit) {
    val p = LocalPal.current
    var recent by remember { mutableStateOf(false) }
    var edit by remember { mutableStateOf<Bookmark?>(null) }
    val sorted = if (recent) marks.rows.sortedByDescending { it.id } else marks.rows.sortedBy { it.locator.toIntOrNull() ?: Int.MAX_VALUE }
    ModalBottomSheet(onDismissRequest = close, containerColor = p.card, contentColor = p.text,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.72f)
            .padding(horizontal = 16.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("Bookmarks", 24, FontWeight.Bold)
                    T("${marks.rows.size} saved locations", 14, color = p.muted)
                }
                TextButton(onClick = close) { Text("Done") }
            }
            if (marks.loaded) {
                Chips(listOf("Book order", "Recently saved"), if (recent) "Recently saved" else "Book order") { recent = it == "Recently saved" }
            }
            if (marks.error.isNotBlank()) {
                T(marks.error, 14, color = p.error)
                TextButton(onClick = { marks.reload() }, enabled = !marks.busy) { Text("Reload") }
            }
            if (marks.undo != null) Row(verticalAlignment = Alignment.CenterVertically) {
                T("Bookmark removed", 14, color = p.muted, mod = Modifier.weight(1f))
                TextButton(onClick = { marks.restore() }, enabled = !marks.busy) { Text("Undo") }
            }
            if (!marks.loaded && marks.error.isEmpty()) T("Loading bookmarks…", 15, color = p.muted)
            if (marks.loaded && sorted.isEmpty()) {
                T("No bookmarks yet", 18, FontWeight.SemiBold)
                T("Save your current reading location to return to it later.", 15, color = p.muted)
                Btn("Save ${marks.location(current).lowercase()}", primary = true, enabled = !marks.busy) { marks.toggle(current) }
            }
            if (sorted.isNotEmpty()) LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sorted, key = { it.id }) { mark ->
                    val n = mark.locator.toIntOrNull()
                    val valid = n != null && n in 0 until count
                    var menu by remember { mutableStateOf(false) }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bg)
                        .clickable(enabled = valid, role = Role.Button) { if (n != null) jump(n) }.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(NavIcon.Bookmark, p.accent, Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(marks.label(mark), color = p.text, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            T(if (!valid) "Location unavailable" else marks.location(n!!) + if (n == current) " · Current" else "", 13, color = p.muted)
                        }
                        Box {
                            IconButton(onClick = { menu = true }, enabled = !marks.busy, modifier = Modifier.size(48.dp).semantics { contentDescription = "Bookmark options" }) { Text("⋮") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; edit = mark })
                                DropdownMenuItem(text = { Text("Remove", color = p.error) }, onClick = { menu = false; marks.remove(mark) })
                            }
                        }
                    }
                }
            }
        }
    }
    edit?.let { mark ->
        var name by remember(mark.id) { mutableStateOf(marks.label(mark)) }
        AlertDialog(onDismissRequest = { edit = null }, title = { Text("Rename bookmark") },
            text = { OutlinedTextField(value = name, onValueChange = { name = it.take(100) }, singleLine = true, label = { Text("Name") }) },
            confirmButton = { TextButton(onClick = { marks.rename(mark, name); edit = null }, enabled = name.isNotBlank() && !marks.busy) { Text("Save") } },
            dismissButton = { TextButton(onClick = { edit = null }) { Text("Cancel") } })
    }
}
