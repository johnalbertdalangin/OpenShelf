package openshelf

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

// ---------- Data ----------
val Green = Color(0xFF146B57)
val Mint = Color(0xFFDDEDE5)
val Red = Color(0xFF9A3B2E)

data class Book(val title: String, val author: String, val fmt: String, val mb: String,
                val source: String, val color: Color, val about: String)

val books = listOf(
    Book("Pride and Prejudice", "Jane Austen", "EPUB", "0.7 MB", "Project Gutenberg", Color(0xFFE4C9B3),
        "Elizabeth Bennet meets the proud Mr. Darcy in a witty story of first impressions, family, and finding your own way. First published in 1813."),
    Book("Alice in Wonderland", "Lewis Carroll", "EPUB", "0.3 MB", "Project Gutenberg", Color(0xFFBAD1C8), "A girl follows a white rabbit into a curious world."),
    Book("Frankenstein", "Mary Shelley", "PDF", "12.4 MB", "Open Library / Internet Archive", Color(0xFFBCC8DE), "A young scientist creates life, and cannot bear the result."),
)
val pages = listOf(
    "Alice was beginning to get very tired of sitting by her sister on the bank, and of having nothing to do.",
    "So she was considering in her own mind whether the pleasure of making a daisy-chain would be worth the trouble of getting up.")

enum class Route { Home, Search, Details, Downloads, Library, Reader, Collections, NewCol, EditCol, Share, Nearby, Sending, Done, Settings }
enum class Dl { Downloading, Paused, Complete }

class Pal(val bg: Color, val card: Color, val text: Color, val muted: Color)
val LocalPal = compositionLocalOf { Pal(Color(0xFFF5F5F0), Color.White, Color(0xFF1B2F29), Color(0xFF5E6F68)) }

class S {
    val stack = mutableStateListOf(Route.Home)
    var tab by mutableStateOf(Route.Home)
    var query by mutableStateOf("Classic literature")
    var filter by mutableStateOf("All")
    var sel by mutableStateOf(books[0])
    var dl by mutableStateOf(Dl.Downloading); var prog by mutableStateOf(0.42f)
    var taleFailed by mutableStateOf(true)
    var size by mutableStateOf(18); var contrast by mutableStateOf(false)
    var theme by mutableStateOf("Light"); var wifi by mutableStateOf(true); var spoken by mutableStateOf(false)
    var colName by mutableStateOf("Study circle")
    val colBooks = mutableStateListOf(books[1], books[0])
    var hasCol by mutableStateOf(true)
    var send by mutableStateOf(0f)
    var page by mutableStateOf(0); var readTheme by mutableStateOf("Sepia"); var bookmarked by mutableStateOf(false)
    val cur get() = stack.last()
    fun go(r: Route) { stack.add(r) }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun goTab(r: Route) { stack.clear(); stack.add(r); tab = r }
}

// ---------- Root ----------
@Composable
fun OpenShelfApp() {
    val s = remember { S() }
    val hc = s.contrast
    val p = when (s.theme) {
        "Dark" -> Pal(Color(0xFF121A17), Color(0xFF1E2925), Color(0xFFE8F0EC), Color(0xFFA3B3AC))
        "Sepia" -> Pal(Color(0xFFFBF6EA), Color(0xFFFFFBF2), Color(0xFF2B2A24), Color(0xFF6B675A))
        else -> Pal(Color(0xFFF5F5F0), Color.White, if (hc) Color.Black else Color(0xFF1B2F29), if (hc) Color(0xFF222222) else Color(0xFF5E6F68))
    }
    CompositionLocalProvider(LocalPal provides p) {
        Column(Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(Modifier.weight(1f)) { Screen(s) }
            NavBar(s)
        }
    }
}

@Composable
fun NavBar(s: S) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().background(p.card).padding(vertical = 10.dp)) {
        listOf(Route.Home to ("⌂" to "Home"), Route.Library to ("▥" to "Library"),
            Route.Collections to ("▭" to "Collections"), Route.Downloads to ("↓" to "Downloads")).forEach { (r, v) ->
            val on = s.tab == r
            Column(Modifier.weight(1f).clickable { s.goTab(r) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) Mint else Color.Transparent)
                    .padding(horizontal = 20.dp, vertical = 4.dp)) { T(v.first, 20, color = if (on) Green else p.muted) }
                T(v.second, 12, if (on) FontWeight.Bold else FontWeight.Normal, if (on) Green else p.muted)
            }
        }
    }
}

// ---------- Building blocks ----------
@Composable
fun T(t: String, sp: Int, w: FontWeight = FontWeight.Normal, color: Color = LocalPal.current.text,
      mod: Modifier = Modifier, align: TextAlign? = null) =
    Text(t, modifier = mod, fontSize = sp.sp, fontWeight = w, color = color, textAlign = align, lineHeight = (sp * 1.3).sp)

@Composable
fun Page(s: S, title: String, root: Boolean = false, bg: Color? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize().background(bg ?: p.bg).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (!root) T("‹", 34, mod = Modifier.clickable { s.back() }.padding(end = 18.dp))
            T(title, if (root) 34 else 24, FontWeight.Bold, mod = Modifier.weight(1f))
            if (root) T("⚙", 28, color = Green, mod = Modifier.clickable { s.go(Route.Settings) })
        }
        Spacer(Modifier.height(16.dp))
        content()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun Card(mod: Modifier = Modifier, bg: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val m = mod.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bg ?: LocalPal.current.card)
    Column((if (onClick != null) m.clickable { onClick() } else m).padding(18.dp), content = content)
}

@Composable
fun Btn(text: String, primary: Boolean = false, tint: Color = Green, mod: Modifier = Modifier, onClick: () -> Unit) {
    Box(mod.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(20.dp))
        .background(if (primary) tint else LocalPal.current.card).clickable { onClick() }.padding(horizontal = 20.dp),
        contentAlignment = Alignment.CenterStart) { T(text, 18, FontWeight.SemiBold, if (primary) Color.White else tint) }
}

@Composable
fun Chips(items: List<String>, sel: String, onSel: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items.forEach {
            val on = it == sel
            Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(18.dp))
                .background(if (on) Green else LocalPal.current.card).clickable { onSel(it) }.padding(start = 20.dp),
                contentAlignment = Alignment.CenterStart) { T(it, 17, FontWeight.SemiBold, if (on) Color.White else Green) }
        }
    }
}

@Composable
fun Cover(b: Book, mod: Modifier, fs: Int = 22) {
    Row(mod.clip(RoundedCornerShape(12.dp)).background(b.color)) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(Color(0x22000000)))
        Column(Modifier.fillMaxSize().padding(horizontal = (fs * 0.6).dp, vertical = (fs * 0.6).dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1B2F29)))
            T(b.title, fs, FontWeight.SemiBold, Color(0xFF1B2F29))
            T(if (fs > 16) b.author.uppercase() else b.author, maxOf(fs / 2, 9), color = Color(0xFF1B2F29))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1B2F29)))
        }
    }
}

@Composable
fun Progress(v: Float) {
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFDDE8E3))) {
        Box(Modifier.fillMaxWidth(v.coerceIn(0f, 1f)).fillMaxHeight().background(Green))
    }
}

@Composable
fun Note(title: String, body: String) = Card(bg = Mint) { T(title, 18, FontWeight.Bold, Green); Spacer(Modifier.height(4.dp)); T(body, 15, color = Green) }

@Composable
fun Foot(t: String) = T(t, 14, color = LocalPal.current.muted, mod = Modifier.padding(vertical = 8.dp))

// ---------- Screens ----------
@Composable
fun Screen(s: S) = when (s.cur) {
    Route.Home -> HomeScreen(s)
    Route.Search -> SearchScreen(s)
    Route.Details -> DetailsScreen(s)
    Route.Downloads -> DownloadsScreen(s)
    Route.Library -> LibraryScreen(s)
    Route.Reader -> ReaderScreen(s)
    Route.Collections -> CollectionsScreen(s)
    Route.NewCol -> NewColScreen(s)
    Route.EditCol -> EditColScreen(s)
    Route.Share -> ShareScreen(s)
    Route.Nearby -> NearbyScreen(s)
    Route.Sending -> SendingScreen(s)
    Route.Done -> DoneScreen(s)
    Route.Settings -> SettingsScreen(s)
}

@Composable
fun HomeScreen(s: S) = Page(s, "OpenShelf", root = true) {
    val p = LocalPal.current
    T("Free to discover. Yours to keep.", 18, color = p.muted)
    Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.card).padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        T("⌕", 26, color = p.muted); Spacer(Modifier.width(12.dp))
        BasicTextField(s.query.takeIf { false } ?: "", { s.query = it.ifBlank { "Classic literature" }; s.go(Route.Search) },
            textStyle = TextStyle(fontSize = 18.sp, color = p.text), modifier = Modifier.weight(1f),
            decorationBox = { inner -> Box { inner() ; T("Search books, authors, subjects", 18, color = p.muted) } })
    }
    Spacer(Modifier.height(24.dp))
    T("Explore your next chapter", 22, FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
    var chip by remember { mutableStateOf("All books") }
    Chips(listOf("All books", "Classics", "Fiction"), chip) { chip = it }
    Spacer(Modifier.height(26.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("The classics, rediscovered", 22, FontWeight.Bold, mod = Modifier.weight(1f))
        T("→", 26, color = Green, mod = Modifier.clickable { s.go(Route.Search) })
    }
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        books.take(2).forEach { b ->
            Column(Modifier.weight(1f).clickable { s.sel = b; s.go(Route.Details) }) {
                Cover(b, Modifier.fillMaxWidth().aspectRatio(0.83f), 22)
                Spacer(Modifier.height(10.dp))
                T(b.title, 17, FontWeight.SemiBold); T("${b.author} · ${b.fmt}", 14, color = p.muted)
            }
        }
    }
}

@Composable
fun SearchScreen(s: S) = Page(s, "Search") {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.card).padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        T("⌕", 26, color = p.muted); Spacer(Modifier.width(12.dp))
        BasicTextField(s.query, { s.query = it }, textStyle = TextStyle(fontSize = 18.sp, color = p.text), modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(16.dp))
    Chips(listOf("All", "EPUB", "PDF"), s.filter) { s.filter = it }
    val res = books.filter { s.filter == "All" || it.fmt == s.filter }
    Spacer(Modifier.height(16.dp))
    T(if (s.filter == "All") "${res.size} free & legal books" else "${res.size} ${s.filter} book${if (res.size > 1) "s" else ""}", 17, color = p.muted)
    Spacer(Modifier.height(12.dp))
    res.forEach { b ->
        Card(Modifier.padding(bottom = 14.dp), onClick = { s.sel = b; s.go(Route.Details) }) {
            Row {
                Cover(b, Modifier.width(68.dp).height(100.dp), 11)
                Spacer(Modifier.width(16.dp))
                Column {
                    T(b.title, 20, FontWeight.Bold); T(b.author, 17, color = p.muted)
                    T("${b.fmt} · ${b.mb}", 16, FontWeight.SemiBold, Green)
                    T(b.source, 14, color = p.muted); T("Public domain (US)", 14, color = p.muted)
                }
            }
        }
    }
    Foot("Sample results · No live API requests")
}

@Composable
fun DetailsScreen(s: S) = Page(s, "Book details") {
    val p = LocalPal.current; val b = s.sel
    Row {
        Cover(b, Modifier.width(118.dp).height(170.dp), 18)
        Spacer(Modifier.width(18.dp))
        Column {
            T("FREE & LEGAL", 13, FontWeight.Bold, Green)
            T(b.title, 28, FontWeight.Bold); T(b.author, 18, color = p.muted)
            Spacer(Modifier.height(6.dp)); T("${b.fmt} · ${b.mb}", 17, FontWeight.Bold, Green)
        }
    }
    Spacer(Modifier.height(24.dp))
    T("About this book", 22, FontWeight.Bold); Spacer(Modifier.height(8.dp))
    T(b.about, 18)
    Spacer(Modifier.height(24.dp))
    Card {
        T("TRUSTED SOURCE", 12, FontWeight.Bold, p.muted)
        T("${b.source} · #1342", 18, FontWeight.Medium)
        T("Public domain in the US. Check local rights.", 14, color = p.muted)
    }
    Spacer(Modifier.height(16.dp))
    Btn("Download free", primary = true) { s.dl = Dl.Downloading; s.prog = 0f; s.tab = Route.Downloads; s.go(Route.Downloads) }
    Spacer(Modifier.height(10.dp))
    Btn("Add to collection") { if (b !in s.colBooks) s.colBooks.add(b); s.hasCol = true; s.goTab(Route.Collections) }
}

@Composable
fun DownloadsScreen(s: S) {
    LaunchedEffect(s.dl) {
        while (s.dl == Dl.Downloading && s.prog < 1f) { delay(120); s.prog += 0.01f }
        if (s.prog >= 1f) s.dl = Dl.Complete
    }
    val p = LocalPal.current
    Page(s, "Downloads") {
        T(if (s.dl == Dl.Complete) "Ready when you are." else "Your next read is on its way.", 28, FontWeight.Bold)
        Spacer(Modifier.height(8.dp)); T("Wi-Fi connected · 2.8 GB available", 16, color = p.muted); Spacer(Modifier.height(20.dp))
        val b = books[0]
        Card {
            Row { Cover(b, Modifier.width(66.dp).height(100.dp), 11); Spacer(Modifier.width(16.dp))
                Column { T(b.title, 20, FontWeight.Bold); Spacer(Modifier.height(10.dp)); T("${b.fmt} · ${b.mb}", 15, color = p.muted) } }
            Spacer(Modifier.height(14.dp))
            T(when (s.dl) { Dl.Downloading -> "Downloading · ${(s.prog * 100).toInt()}%"; Dl.Paused -> "Paused · Progress saved"; Dl.Complete -> "Complete · Available offline" }, 17, FontWeight.SemiBold, Green)
            Spacer(Modifier.height(8.dp)); Progress(if (s.dl == Dl.Complete) 1f else s.prog)
        }
        Spacer(Modifier.height(16.dp))
        Btn(when (s.dl) { Dl.Downloading -> "Pause download"; Dl.Paused -> "Resume download"; Dl.Complete -> "Open book" }, primary = true) {
            when (s.dl) { Dl.Downloading -> s.dl = Dl.Paused; Dl.Paused -> s.dl = Dl.Downloading; Dl.Complete -> { s.goTab(Route.Library); s.go(Route.Reader) } }
        }
        Spacer(Modifier.height(24.dp)); T("Also on your shelf", 22, FontWeight.Bold); Spacer(Modifier.height(12.dp))
        Card(Modifier.padding(bottom = 12.dp)) { T("Alice in Wonderland", 20, FontWeight.Bold); T("Complete · EPUB · 0.3 MB", 16, color = Green) }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    T("A Tale of Two Cities", 20, FontWeight.Bold)
                    if (s.taleFailed) T("Failed · Connection lost", 16, color = Red) else T("Complete · EPUB · 0.8 MB", 16, color = Green)
                }
                if (s.taleFailed) Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xFFF6E8E2)).clickable { s.taleFailed = false }
                    .padding(horizontal = 26.dp, vertical = 16.dp)) { T("Retry", 17, FontWeight.Bold, Red) }
            }
        }
    }
}

@Composable
fun LibraryScreen(s: S) = Page(s, "My library", root = true) {
    val p = LocalPal.current; val a = books[1]
    T("Good books, no connection needed.", 17, color = p.muted); Spacer(Modifier.height(16.dp))
    Card(bg = Mint) { T("✓  Saved on this device · Read anywhere", 17, color = Green) }
    Spacer(Modifier.height(24.dp)); T("Continue reading", 24, FontWeight.Bold); Spacer(Modifier.height(12.dp))
    Card(onClick = { s.go(Route.Reader) }) {
        Row { Cover(a, Modifier.width(92.dp).height(126.dp), 13); Spacer(Modifier.width(18.dp))
            Column(Modifier.weight(1f)) { T(a.title, 21, FontWeight.Bold); T(a.author, 17, color = p.muted); Spacer(Modifier.height(10.dp))
                T("Chapter 1 · 8% read", 16, FontWeight.SemiBold, Green); Spacer(Modifier.height(8.dp)); Progress(0.08f) } }
    }
    Spacer(Modifier.height(24.dp)); T("Your downloaded books", 24, FontWeight.Bold); Spacer(Modifier.height(12.dp))
    if (s.dl == Dl.Complete) Card(onClick = { s.go(Route.Reader) }) { T(books[0].title, 20, FontWeight.Bold); T("${books[0].author} · EPUB · Offline", 15, color = Green) }
    else Card { T("Your next read belongs here.", 22, FontWeight.Bold); Spacer(Modifier.height(8.dp))
        T("Download a free book to add it to this shelf. Your books stay available without internet.", 17, color = p.muted) }
    Spacer(Modifier.height(16.dp)); Btn("Find another free book") { s.goTab(Route.Home) }
}

@Composable
fun ReaderScreen(s: S) {
    val bg = when (s.readTheme) { "Dark" -> Color(0xFF1A1A18); "Light" -> Color.White; else -> Color(0xFFFBF6EA) }
    val fg = if (s.readTheme == "Dark") Color(0xFFE8E4D8) else Color(0xFF2B2A24)
    Page(s, "Now reading", bg = bg) {
        T("Alice’s Adventures in Wonderland", 22, FontWeight.Bold, fg); Spacer(Modifier.height(6.dp))
        T("Offline · Chapter 1 · Sample", 14, color = fg); Spacer(Modifier.height(20.dp))
        T(pages[s.page], s.size + 4, color = fg, mod = Modifier.defaultMinSize(minHeight = 300.dp))
        Card {
            Row { Column(Modifier.weight(1f)) { T("TEXT SIZE", 12, FontWeight.Bold, LocalPal.current.muted); Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    T("A−", 18, FontWeight.Bold, Green, Modifier.clickable { s.size = maxOf(12, s.size - 1) })
                    T("A+", 18, FontWeight.Bold, Green, Modifier.clickable { s.size = minOf(30, s.size + 1) }) } }
                Column(Modifier.weight(1.4f)) { T("PAGE THEME", 12, FontWeight.Bold, LocalPal.current.muted); Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        listOf("Light", "Sepia", "Dark").forEach { t -> T(t, 17, if (s.readTheme == t) FontWeight.ExtraBold else FontWeight.SemiBold, Green, Modifier.clickable { s.readTheme = t }) } } } }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) { Btn(if (s.bookmarked) "Bookmarked ✓" else "Bookmark") { s.bookmarked = !s.bookmarked } }
                Box(Modifier.weight(1f)) { Btn("Read aloud", primary = true) { } }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { Btn("← Previous") { s.page = maxOf(0, s.page - 1) } }
            T("${s.page + 1}  of 2", 16, color = fg)
            Box(Modifier.weight(1f)) { Btn("Next →") { s.page = minOf(1, s.page + 1) } }
        }
    }
}

@Composable
fun CollectionsScreen(s: S) = Page(s, "Collections", root = true) {
    val p = LocalPal.current
    T("Better books. Better together.", 26, FontWeight.Bold); Spacer(Modifier.height(6.dp))
    T("Gather your reading. Share the discovery.", 17, color = p.muted); Spacer(Modifier.height(20.dp))
    if (s.hasCol) Card {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { s.colBooks.forEach { Cover(it, Modifier.width(76.dp).height(84.dp), 11) } }
        Spacer(Modifier.height(16.dp)); T("The ${s.colName.lowercase()}".replace("The study circle", "The classics club"), 26, FontWeight.Bold)
        T("A shared shelf for curious minds", 16, color = p.muted); Spacer(Modifier.height(10.dp))
        T("Manage books & share →", 16, FontWeight.Bold, Green, Modifier.clickable { s.go(Route.EditCol) })
    }
    Spacer(Modifier.height(14.dp))
    Card { T("A shelf for your next class?", 21, FontWeight.Bold); Spacer(Modifier.height(6.dp)); T("Create a collection and make it yours.", 17, color = p.muted) }
    Spacer(Modifier.height(24.dp)); Btn("+  Create collection", primary = true) { s.go(Route.NewCol) }
    Foot("Only legal sources. Always credited.")
}

@Composable
fun NewColScreen(s: S) = Page(s, "New collection") {
    val p = LocalPal.current
    T("Make room for a good idea.", 28, FontWeight.Bold); Spacer(Modifier.height(10.dp))
    T("Create a collection for class, a friend, or you.", 17, color = p.muted); Spacer(Modifier.height(20.dp))
    Card { T("COLLECTION NAME", 12, FontWeight.Bold, p.muted)
        BasicTextField(s.colName, { s.colName = it }, textStyle = TextStyle(fontSize = 24.sp, color = p.text), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
    Spacer(Modifier.height(16.dp)); T("Choose a sample name", 17, color = p.muted); Spacer(Modifier.height(10.dp))
    Chips(listOf("Study circle", "Weekend reads"), s.colName) { s.colName = it }
    Spacer(Modifier.height(18.dp)); Note("A small shelf, a shared adventure.", "This demo uses sample names. Add or remove books on the next screen.")
    Spacer(Modifier.height(20.dp)); Btn("Create collection", primary = true) { s.hasCol = true; s.back(); s.go(Route.EditCol) }
    Spacer(Modifier.height(10.dp)); Btn("Cancel") { s.back() }
}

@Composable
fun EditColScreen(s: S) = Page(s, "Edit collection") {
    val p = LocalPal.current
    T(s.colName, 30, FontWeight.Bold); Spacer(Modifier.height(8.dp)); T("Choose books to include in your collection.", 17, color = p.muted); Spacer(Modifier.height(20.dp))
    s.colBooks.toList().forEach { b ->
        Card(Modifier.padding(bottom = 14.dp)) {
            Row { Cover(b, Modifier.width(66.dp).height(88.dp), 10); Spacer(Modifier.width(16.dp))
                Column { T(b.title, 20, FontWeight.Bold); T(b.author, 16, color = p.muted); T("Public domain · ${b.fmt}", 14, color = Green)
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Mint).clickable { s.colBooks.remove(b) }.padding(horizontal = 26.dp, vertical = 14.dp)) { T("Remove", 17, FontWeight.Bold, Green) } } }
        }
    }
    Spacer(Modifier.height(12.dp)); Btn("Share collection", primary = true) { s.go(Route.Share) }
    Spacer(Modifier.height(10.dp)); Btn("Done") { s.goTab(Route.Collections) }
    Foot("Source links travel with every collection.")
}

@Composable
fun ShareScreen(s: S) = Page(s, "Share collection") {
    val p = LocalPal.current
    T("Pass on a good read.", 28, FontWeight.Bold); Spacer(Modifier.height(10.dp)); T(s.colName, 20, FontWeight.SemiBold, Green); Spacer(Modifier.height(14.dp))
    Card { T("IN THIS COLLECTION", 12, FontWeight.Bold, p.muted); Spacer(Modifier.height(8.dp)); s.colBooks.forEach { T(it.title, 18, mod = Modifier.padding(vertical = 5.dp)) } }
    Spacer(Modifier.height(16.dp))
    Card(onClick = { s.go(Route.Done) }) { Row { T("↗", 30, color = Green); Spacer(Modifier.width(24.dp))
        Column { T("Share Link", 22, FontWeight.Bold); T("Send a reading list. Friends download from the original, legal sources.", 15, color = p.muted) } } }
    Spacer(Modifier.height(14.dp))
    Card(onClick = { s.go(Route.Nearby) }) { Row { T("⇄", 30, color = Green); Spacer(Modifier.width(24.dp))
        Column { T("Nearby Sharing", 22, FontWeight.Bold); T("Send public-domain files directly. No internet needed.", 15, color = p.muted) } } }
    Foot("Demo only · No real files or links are sent."); Btn("Edit books") { s.back() }
}

@Composable
fun NearbyScreen(s: S) = Page(s, "Nearby sharing") {
    val p = LocalPal.current
    T("Find a friend nearby.", 28, FontWeight.Bold); Spacer(Modifier.height(10.dp))
    T("Bluetooth & Wi-Fi connect your devices.\nKeep both phones close and OpenShelf open.", 17, color = p.muted); Spacer(Modifier.height(24.dp))
    Box(Modifier.align(Alignment.CenterHorizontally).size(140.dp).clip(RoundedCornerShape(36.dp)).background(Mint), contentAlignment = Alignment.Center) { T("⇄", 60, color = Green) }
    Spacer(Modifier.height(24.dp)); T("1 device found", 18, FontWeight.Bold, Green); Spacer(Modifier.height(10.dp))
    Card(onClick = { s.send = 0f; s.go(Route.Sending) }) { T("Sam’s Pixel", 22, FontWeight.Bold); T("Ready to receive  ·  Tap to connect →", 16, color = Green) }
    Spacer(Modifier.height(20.dp)); Note("Only books you can legally share", "This sample sends public-domain books only. Nearby permission is simulated for this demo.")
    Spacer(Modifier.height(20.dp)); Btn("Scan again") { }
}

@Composable
fun SendingScreen(s: S) {
    LaunchedEffect(Unit) { while (s.send < 1f) { delay(80); s.send += 0.03f }; s.back(); s.go(Route.Done) }
    Page(s, "Sending collection") {
        T("A good read is on its way.", 28, FontWeight.Bold); Spacer(Modifier.height(10.dp)); T("Sending to Sam’s Pixel", 17, color = LocalPal.current.muted); Spacer(Modifier.height(24.dp))
        Card { T("⇄", 56, color = Green, mod = Modifier.align(Alignment.CenterHorizontally)); T(s.colName, 28, FontWeight.Bold)
            T("Public-domain books · Nearby connection", 15, color = LocalPal.current.muted); Spacer(Modifier.height(14.dp)); Progress(s.send)
            Spacer(Modifier.height(8.dp)); T("Sending · ${(minOf(s.send, 1f) * 100).toInt()}%", 16, FontWeight.Bold, Green) }
        Spacer(Modifier.height(20.dp)); T("Keep the phones close. This will only take a moment in the simulated transfer.", 17, color = LocalPal.current.muted)
        Spacer(Modifier.height(40.dp)); Btn("Cancel transfer") { s.send = 2f; s.back() }
    }
}

@Composable
fun DoneScreen(s: S) = Page(s, "All set") {
    Box(Modifier.align(Alignment.CenterHorizontally).size(100.dp).clip(RoundedCornerShape(50.dp)).background(Mint), contentAlignment = Alignment.Center) { T("✓", 48, color = Green) }
    Spacer(Modifier.height(24.dp)); T("Collection shared", 32, FontWeight.Bold, mod = Modifier.align(Alignment.CenterHorizontally))
    T("Your reading list is ready to send.", 17, color = LocalPal.current.muted, mod = Modifier.align(Alignment.CenterHorizontally)); Spacer(Modifier.height(28.dp))
    Card { T(s.colName, 26, FontWeight.Bold); Spacer(Modifier.height(6.dp)); T("Share link", 17, FontWeight.SemiBold, Green) }
    Foot("Simulation complete · No data left this demo."); Spacer(Modifier.height(16.dp))
    Btn("Back to collections", primary = true) { s.goTab(Route.Collections) }
    Spacer(Modifier.height(10.dp)); Btn("Share another way") { s.back() }
}

@Composable
fun SettingsScreen(s: S) = Page(s, "Settings") {
    val p = LocalPal.current
    @Composable fun Toggle(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) = Card(Modifier.padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { T(title, 20, FontWeight.Bold); T(sub, 15, color = p.muted) }
            Box(Modifier.clip(RoundedCornerShape(24.dp)).background(if (on) Green else Mint).clickable { set(!on) }.padding(horizontal = 28.dp, vertical = 16.dp)) {
                T(if (on) "On" else "Off", 17, FontWeight.Bold, if (on) Color.White else Green) } }
    }
    T("Make yourself comfortable.", 28, FontWeight.Bold); Spacer(Modifier.height(8.dp)); T("Preferences stay with you during this demo.", 16, color = p.muted); Spacer(Modifier.height(18.dp))
    Card(Modifier.padding(bottom = 12.dp)) { T("Reading text size", 21, FontWeight.Bold); T("Adjustable in the reader, too.", 15, color = p.muted); Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(40.dp), verticalAlignment = Alignment.CenterVertically) {
            T("A−", 20, FontWeight.Bold, Green, Modifier.clickable { s.size = maxOf(12, s.size - 1) })
            T("A+", 20, FontWeight.Bold, Green, Modifier.clickable { s.size = minOf(30, s.size + 1) }); T("${s.size}", 24, FontWeight.Bold) } }
    Toggle("High contrast", "Stronger text & surfaces", s.contrast) { s.contrast = it }
    T("App theme", 22, FontWeight.Bold, mod = Modifier.padding(vertical = 8.dp))
    Chips(listOf("Light", "Dark", "Sepia"), s.theme) { s.theme = it }; Spacer(Modifier.height(12.dp))
    Toggle("Wi-Fi-only downloads", "Save your mobile data", s.wifi) { s.wifi = it }
    Toggle("Spoken navigation", "Simulate screen-reader support", s.spoken) { s.spoken = it }
    Foot("OpenShelf 1.0 · Student prototype · Sample data")
}
