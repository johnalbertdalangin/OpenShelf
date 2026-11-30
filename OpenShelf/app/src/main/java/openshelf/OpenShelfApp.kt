package openshelf

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.selection.toggleable
import androidx.activity.compose.BackHandler
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.speech.RecognizerIntent
import ph.edu.openshelf.data.*
import java.io.File
import androidx.compose.ui.graphics.asImageBitmap

// ---------- Shared visual tokens ----------
private val BrandGreen = Color(0xFF146B57)
private val BrandMint = Color(0xFFDDEDE5)
private val ErrorRed = Color(0xFF9A3B2E)
private val SurfaceLight = Color(0xFFF5F5F0)
private val SurfaceDark = Color(0xFF101512)
private val SurfaceSepia = Color(0xFFFBF6EA)
private val CardDark = Color(0xFF191F1C)
private val TextLight = Color(0xFF1B2F29)
private val TextDark = Color(0xFFD8E0DB)
private val MutedLight = Color(0xFF5E6F68)
private val MutedDark = Color(0xFF91A097)
private val SpacingPage: Dp
    @Composable get() = when (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp) {
        in 0..359 -> 12.dp
        in 360..599 -> 16.dp
        else -> 24.dp
    }
private val ShapeCard = RoundedCornerShape(20.dp)
private val ShapeControl = RoundedCornerShape(16.dp)

// Compatibility aliases for existing screen code.
val Green = BrandGreen
val Mint = BrandMint
val Red = ErrorRed

data class Book(
    val title: String,
    val author: String,
    val fmt: String,
    val mb: String,
    val source: String,
    val color: Color,
    val about: String,
    val coverUrl: String? = null,
    val offer: BookOffer? = null
)

class ShelfCollection(
    val id: Int,
    initialName: String,
    initialDescription: String,
    val books: MutableList<Book>
) {
    var name by mutableStateOf(initialName)
    var description by mutableStateOf(initialDescription)
}

val books = listOf(
    Book("Pride and Prejudice", "Jane Austen", "EPUB", "Size unavailable", "Gutendex", Color(0xFFE4C9B3),
        "Elizabeth Bennet meets the proud Mr. Darcy in a witty story of first impressions, family, and finding your own way. First published in 1813."),
    Book("Alice in Wonderland", "Lewis Carroll", "EPUB", "Size unavailable", "Gutendex", Color(0xFFBAD1C8), "A girl follows a white rabbit into a curious world."),
    Book("Frankenstein", "Mary Shelley", "EPUB", "Size unavailable", "Gutendex", Color(0xFFBCC8DE), "A young scientist creates life, and cannot bear the result."),
    Book("The Adventures of Sherlock Holmes", "Arthur Conan Doyle", "EPUB", "Size unavailable", "Gutendex", Color(0xFFE1B247), "Sherlock Holmes investigates a collection of curious cases in Victorian London."),
)
enum class Route { Home, Search, Browse, Details, Downloads, Library, Reader, Collections, NewCol, EditCol, AddColBooks, Share, Nearby, Preview, Settings }

class Pal(
    val bg: Color,
    val card: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accentContent: Color,
    val accentSurface: Color,
    val outline: Color,
    val error: Color,
    val highContrast: Boolean = false
)
val LocalPal = compositionLocalOf {
    Pal(SurfaceLight, Color.White, TextLight, MutedLight, BrandGreen, Color.White, BrandMint, Color(0xFFD7E0DA), ErrorRed)
}
private val LocalMotionEnabled = compositionLocalOf { true }

internal fun systemAnimationsEnabled(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        ValueAnimator.areAnimatorsEnabled()
    } else {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }

class S(val data: ConnectedShelf, val scope: CoroutineScope) {
    val known = mutableStateListOf<Book>()
    var loaded by mutableStateOf(false)
    var storageFailure by mutableStateOf("")
    var storageAttempt by mutableIntStateOf(0)
    var lineSpacing by mutableFloatStateOf(1.3f)
    var speechRate by mutableFloatStateOf(1f)
    var preview by mutableStateOf<CollectionPreview?>(null)
    var previewError by mutableStateOf("")
    fun register(offers: List<BookOffer>) {
        for (item in offers) {
            val index = known.indexOfFirst { offer(it).key == item.key }
            if (index < 0) known.add(item.displayBook()) else known[index] = item.displayBook()
            // Upgrade a previously imported offline reference once its real edition resolves.
            for (collection in collections) {
                val member = collection.books.indexOfFirst { old -> offer(old).let { it.source == item.source && it.editionId == item.editionId && it.format.isBlank() } }
                if (member >= 0) collection.books[member] = item.displayBook()
            }
        }
    }
    fun offer(b: Book) = b.offer ?: featuredOffers.first { it.title == b.title }
    fun collectionKey(book: Book) = offer(book).let { it.source to it.editionId }
    fun sameEdition(a: Book, b: Book) = collectionKey(a) == collectionKey(b)
    fun requestCollection(book: Book) {
        goTab(Route.Collections)
        pendingCollectionBook = book
        collectionFeedback = null
    }
    fun download(b: Book, retry: Boolean = false) {
        data.error = ""
        if (!offer(b).canDownload) {
            data.error = if (offer(b).source == "archive") "Source download unavailable." else "Rights not verified. Download unavailable."
            return
        }
        goTab(Route.Downloads)
        scope.launch {
            try {
                val selected = offer(b)
                // A bundled match can be tapped before the search coroutine stores it.
                if (selected in localOffers && data.backend.library.offer(selected.key) == null)
                    data.backend.rememberBooks(listOf(selected))
                data.backend.enqueue(selected, wifi, retry); data.refresh()
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                data.error = e.message ?: "Download failed."
                try { register(data.backend.knownBooks()) }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { /* Keep the original download error visible. */ }
            }
        }
    }
    fun openBook(b: Book) {
        scope.launch {
            val key = offer(b).key
            try {
                val stored = data.backend.library.progress(key)
                sel = b
                page = stored?.locator?.toIntOrNull() ?: 0
                go(Route.Reader)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { data.error = e.message ?: "Could not open this book." }
        }
    }
    fun turnPage(number: Int) {
        page = number
        val position = ReadingProgress(offer(sel).key, number.toString())
        scope.launch {
            try { data.backend.library.saveProgress(position) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { data.error = "Could not save reading progress. Check device storage." }
        }
    }
    val stack = mutableStateListOf(Route.Home)
    var tab by mutableStateOf(Route.Home)
    var query by mutableStateOf("")
    var searchCategory by mutableStateOf(false)
    var filter by mutableStateOf("All")
    var browseTitle by mutableStateOf("All Books")
    var browseFilter by mutableStateOf("All")
    var homeGenre by mutableStateOf("All Books")
    var sel by mutableStateOf(books[0])
    val downloadedBooks = mutableStateListOf<Book>()
    var size by mutableStateOf(18); var contrast by mutableStateOf(false)
    var theme by mutableStateOf(data.context.getSharedPreferences("reader-settings", 0).getString("theme", "Light")?.takeIf { it in listOf("System", "Light", "Dark", "Sepia") } ?: "Light"); var wifi by mutableStateOf(true)
    var colName by mutableStateOf("")
    var colDescription by mutableStateOf("")
    var showCollectionNameError by mutableStateOf(false)
    var collectionNameError by mutableStateOf("Enter a collection name to continue.")
    val collections = mutableStateListOf<ShelfCollection>()
    internal val collectionDownloads = CollectionDownloads()
    var activeCollectionId by mutableStateOf<Int?>(null)
    var pendingCollectionCreationId by mutableStateOf<Int?>(null)
    var showDeleteCollectionConfirmation by mutableStateOf(false)
    var nextCollectionId = 1
    var pendingCollectionBook by mutableStateOf<Book?>(null)
    var collectionFeedback by mutableStateOf<String?>(null)
    val activeCollection: ShelfCollection?
        get() = collections.firstOrNull { it.id == activeCollectionId }
    var page by mutableStateOf(0)
    
    var readFont by mutableStateOf("Times New Roman")
    var readerControlsExpanded by mutableStateOf(true)
    
    val cur get() = stack.last()
    fun go(r: Route) {
        if (r == Route.Reader) {
            readerControlsExpanded = false
        }
        stack.add(r)
    }
    fun browseSubject(title: String) {
        browseTitle = title
        browseFilter = "All"
        stack.add(Route.Browse)
    }
    fun back() {
        if (cur == Route.EditCol && pendingCollectionCreationId == activeCollectionId) {
            pendingCollectionCreationId = null
        }
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    fun goTab(r: Route) {
        if (cur == Route.EditCol && pendingCollectionCreationId == activeCollectionId) {
            pendingCollectionCreationId = null
        }
        pendingCollectionBook = null
        stack.clear()
        stack.add(r)
        tab = r
    }
}

// ---------- Root ----------
@Composable
fun OpenShelfApp(incoming: String?, consumed: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val s = remember { S(ConnectedShelf.get(context), scope) }
    ShelfStorage(s)
    if (s.storageFailure.isNotEmpty() || !s.loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(s.storageFailure.ifEmpty { "Opening library…" })
                if (s.storageFailure.isNotEmpty()) Btn("Retry storage") { s.storageAttempt++ }
            }
        }
        return
    }
    LaunchedEffect(incoming) {
        if (incoming != null) {
            s.preview = runCatching { CollectionLinks.decode(incoming,setOf("gutendex","archive","openstax","standardebooks","greenteapress","googlebooks")) }.getOrNull()
            s.previewError = if (s.preview == null) "Invalid or unsupported collection link." else ""
            s.go(Route.Preview)
            consumed()
        }
    }
    LaunchedEffect(s.cur) {
        while (true) {
            try { s.data.refresh() } catch (e: Exception) {
                if (e is CancellationException) throw e
                s.data.error = e.message ?: "Unable to refresh downloads."
            }
            val saved = s.data.records.filter { it.status == "ready" }.map { record ->
                s.known.firstOrNull { s.offer(it).key == record.key }
                    ?: record.savedBook()
            }
            if (s.downloadedBooks.toList() != saved) {
                s.downloadedBooks.clear()
                s.downloadedBooks.addAll(saved)
            }
            delay(if (s.cur == Route.Downloads) 1000L else 5000L)
        }
    }
    val motionEnabled = systemAnimationsEnabled(context)
    val darkSystem = isSystemInDarkTheme()
    val resolvedTheme = if (s.theme == "System") (if (darkSystem) "Dark" else "Light") else s.theme
    val p = when (resolvedTheme) {
        "Dark" -> Pal(
            if (s.contrast) Color.Black else SurfaceDark,
            if (s.contrast) Color(0xFF111111) else CardDark,
            if (s.contrast) Color.White else TextDark,
            if (s.contrast) Color(0xFFE0E0E0) else MutedDark,
            if (s.contrast) Color(0xFF62C7A3) else Color(0xFF5B9A82),
            Color(0xFF071710),
            if (s.contrast) Color(0xFF18352A) else Color(0xFF25332C),
            if (s.contrast) Color(0xFFB9C7C0) else Color(0xFF3B4942),
            Color(0xFFFFB4A8), s.contrast
        )
        "Sepia" -> Pal(
            if (s.contrast) Color(0xFFFFF9E8) else SurfaceSepia,
            Color(0xFFFFFBF2),
            if (s.contrast) Color(0xFF17130C) else Color(0xFF2B2A24),
            if (s.contrast) Color(0xFF383226) else Color(0xFF625E53),
            if (s.contrast) Color(0xFF493016) else Color(0xFF69513A),
            Color.White,
            if (s.contrast) Color(0xFFF0DFC0) else Color(0xFFEDE1CB),
            if (s.contrast) Color(0xFF463E30) else Color(0xFFD9CEBB),
            ErrorRed, s.contrast
        )
        else -> Pal(
            SurfaceLight, Color.White,
            if (s.contrast) Color.Black else TextLight,
            if (s.contrast) Color(0xFF303030) else MutedLight,
            BrandGreen,
            Color.White,
            if (s.contrast) Color(0xFFC8E6D8) else BrandMint,
            if (s.contrast) Color(0xFF59645E) else Color(0xFFD7E0DA),
            ErrorRed, s.contrast
        )
    }
    val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()
    SideEffect {
        activity?.window?.let { window ->
            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = resolvedTheme != "Dark"
                isAppearanceLightNavigationBars = resolvedTheme != "Dark"
            }
        }
    }
    BackHandler(enabled = s.stack.size > 1) { s.back() }
    val colors = (if (resolvedTheme == "Dark") androidx.compose.material3.darkColorScheme() else androidx.compose.material3.lightColorScheme()).copy(
        primary = p.accent, onPrimary = p.accentContent, primaryContainer = p.accentSurface, onPrimaryContainer = p.text,
        secondary = p.accent, onSecondary = p.accentContent, secondaryContainer = p.accentSurface, onSecondaryContainer = p.text,
        background = p.bg, onBackground = p.text, surface = p.card, onSurface = p.text,
        surfaceVariant = p.accentSurface, onSurfaceVariant = p.muted, outline = p.outline, error = p.error,
        surfaceTint = p.accent, surfaceContainer = p.card, surfaceContainerHigh = p.card, surfaceContainerHighest = p.card,
        surfaceContainerLow = p.card, surfaceContainerLowest = p.bg)
    androidx.compose.material3.MaterialTheme(colorScheme = colors) {
    CompositionLocalProvider(LocalPal provides p, LocalMotionEnabled provides motionEnabled) {
        Column(Modifier.fillMaxSize().background(p.bg).windowInsetsPadding(WindowInsets.safeDrawing)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                AnimatedContent(
                    targetState = s.cur,
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth(),
                    transitionSpec = {
                        if (motionEnabled) {
                            (fadeIn(tween(190)) + slideInHorizontally(tween(190)) { it / 24 }) togetherWith
                                fadeOut(tween(150))
                        } else {
                            EnterTransition.None togetherWith ExitTransition.None
                        }
                    },
                    label = "screen transition"
                ) { route -> Screen(s, route) }
            }
            if (s.cur != Route.Reader) NavBar(s)
        }
    }
    }
}

@Composable
fun NavBar(s: S) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().background(p.card).padding(vertical = 4.dp)) {
        listOf(
            Triple(Route.Home, NavIcon.Home, "Home"),
            Triple(Route.Library, NavIcon.Library, "Library"),
            Triple(Route.Collections, NavIcon.Collections, "Collections"),
            Triple(Route.Downloads, NavIcon.Downloads, "Downloads")
        ).forEach { (route, icon, label) ->
            val selected = s.tab == route
            val selectionColor = if (selected) p.accentSurface else Color.Transparent
            val iconColor = if (selected) p.accent else p.muted
            val labelColor = if (selected) p.accent else p.muted
            Column(
                Modifier.weight(1f).heightIn(min = 64.dp)
                    .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = { s.goTab(route) })
                    .semantics { contentDescription = "$label tab${if (selected) ", selected" else ""}" },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier.clip(ShapeControl)
                        .background(selectionColor)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) { AppIcon(icon, iconColor, Modifier.size(24.dp)) }
                T(label, 12, if (selected) FontWeight.Bold else FontWeight.Medium, labelColor)
            }
        }
    }
}

enum class NavIcon { Home, Library, Collections, Downloads, Search, Settings, Back, Forward, Share, Nearby, Check, ChevronUp, ChevronDown, ChevronLeft, ChevronRight, Info, Pause, Play, Retry, Bookmark, Speaker }

@Composable
fun AppIcon(icon: NavIcon, tint: Color, modifier: Modifier = Modifier.size(24.dp)) {
    androidx.compose.foundation.Canvas(modifier.semantics { contentDescription = icon.name }) {
        val sw = (if (icon == NavIcon.Settings) 2.2f else 1.9f).dp.toPx()
        val w = size.width
        val h = size.height
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(tint, Offset(x1, y1), Offset(x2, y2), sw)
        fun circle(x: Float, y: Float, radius: Float) =
            drawCircle(tint, radius, Offset(x, y), style = Stroke(sw))
        when (icon) {
            NavIcon.Home -> {
                line(w * .14f, h * .47f, w * .5f, h * .16f); line(w * .5f, h * .16f, w * .86f, h * .47f)
                line(w * .24f, h * .43f, w * .24f, h * .86f); line(w * .76f, h * .43f, w * .76f, h * .86f)
                line(w * .24f, h * .86f, w * .76f, h * .86f); line(w * .44f, h * .86f, w * .44f, h * .62f); line(w * .56f, h * .86f, w * .56f, h * .62f)
            }
            NavIcon.Library -> {
                line(w * .18f, h * .16f, w * .82f, h * .16f); line(w * .18f, h * .84f, w * .82f, h * .84f)
                line(w * .18f, h * .16f, w * .18f, h * .84f); line(w * .82f, h * .16f, w * .82f, h * .84f)
                line(w * .5f, h * .16f, w * .5f, h * .84f)
            }
            NavIcon.Collections -> {
                line(w * .18f, h * .22f, w * .82f, h * .22f); line(w * .18f, h * .78f, w * .82f, h * .78f)
                line(w * .18f, h * .22f, w * .18f, h * .78f); line(w * .82f, h * .22f, w * .82f, h * .78f)
                line(w * .3f, h * .4f, w * .7f, h * .4f); line(w * .3f, h * .58f, w * .7f, h * .58f)
            }
            NavIcon.Downloads -> {
                line(w * .5f, h * .14f, w * .5f, h * .65f); line(w * .3f, h * .47f, w * .5f, h * .67f); line(w * .7f, h * .47f, w * .5f, h * .67f)
                line(w * .2f, h * .78f, w * .8f, h * .78f); line(w * .2f, h * .78f, w * .2f, h * .88f); line(w * .8f, h * .78f, w * .8f, h * .88f)
            }
            NavIcon.Search -> { circle(w * .43f, h * .43f, w * .25f); line(w * .61f, h * .61f, w * .86f, h * .86f) }
            NavIcon.Settings -> {
                val gear = androidx.compose.ui.graphics.Path()
                for (i in 0 until 24) {
                    val angle = Math.toRadians(i * 15.0 - 90.0)
                    val radius = if (i % 3 == 1) .34f else .43f
                    val x = w * (.5f + kotlin.math.cos(angle).toFloat() * radius)
                    val y = h * (.5f + kotlin.math.sin(angle).toFloat() * radius)
                    if (i == 0) gear.moveTo(x, y) else gear.lineTo(x, y)
                }
                gear.close()
                drawPath(gear, tint, style = Stroke(sw))
                circle(w * .5f, h * .5f, w * .15f)
            }
            NavIcon.Back -> { line(w * .78f, h * .5f, w * .22f, h * .5f); line(w * .22f, h * .5f, w * .47f, h * .25f); line(w * .22f, h * .5f, w * .47f, h * .75f) }
            NavIcon.Forward -> { line(w * .22f, h * .5f, w * .78f, h * .5f); line(w * .78f, h * .5f, w * .53f, h * .25f); line(w * .78f, h * .5f, w * .53f, h * .75f) }
            NavIcon.Share -> { circle(w * .72f, h * .22f, w * .11f); circle(w * .25f, h * .5f, w * .11f); circle(w * .72f, h * .78f, w * .11f); line(w * .35f, h * .45f, w * .62f, h * .28f); line(w * .35f, h * .55f, w * .62f, h * .72f) }
            NavIcon.Nearby -> { circle(w * .5f, h * .5f, w * .12f); circle(w * .5f, h * .5f, w * .32f); line(w * .5f, h * .08f, w * .5f, h * .24f); line(w * .5f, h * .76f, w * .5f, h * .92f) }
            NavIcon.Check -> { line(w * .2f, h * .52f, w * .42f, h * .73f); line(w * .42f, h * .73f, w * .82f, h * .28f) }
            NavIcon.ChevronUp -> { line(w * .22f, h * .62f, w * .5f, h * .34f); line(w * .5f, h * .34f, w * .78f, h * .62f) }
            NavIcon.ChevronDown -> { line(w * .22f, h * .38f, w * .5f, h * .66f); line(w * .5f, h * .66f, w * .78f, h * .38f) }
            NavIcon.ChevronLeft -> { line(w * .62f, h * .22f, w * .34f, h * .5f); line(w * .34f, h * .5f, w * .62f, h * .78f) }
            NavIcon.ChevronRight -> { line(w * .38f, h * .22f, w * .66f, h * .5f); line(w * .66f, h * .5f, w * .38f, h * .78f) }
            NavIcon.Info -> {
                circle(w * .5f, h * .5f, w * .38f)
                drawCircle(tint, sw * 0.7f, Offset(w * .5f, h * .32f))
                line(w * .5f, h * .46f, w * .5f, h * .7f)
            }
            NavIcon.Pause -> {
                line(w * .36f, h * .24f, w * .36f, h * .76f)
                line(w * .64f, h * .24f, w * .64f, h * .76f)
            }
            NavIcon.Play -> {
                val play = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * .32f, h * .22f)
                    lineTo(w * .78f, h * .5f)
                    lineTo(w * .32f, h * .78f)
                    close()
                }
                drawPath(play, tint)
            }
            NavIcon.Retry -> {
                drawArc(
                    color = tint,
                    startAngle = -35f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(w * .18f, h * .18f),
                    size = Size(w * .64f, h * .64f),
                    style = Stroke(sw)
                )
                line(w * .66f, h * .16f, w * .82f, h * .32f)
                line(w * .82f, h * .32f, w * .62f, h * .38f)
            }
            NavIcon.Bookmark -> {
                val bookmark = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * .25f, h * .16f)
                    lineTo(w * .75f, h * .16f)
                    lineTo(w * .75f, h * .84f)
                    lineTo(w * .5f, h * .65f)
                    lineTo(w * .25f, h * .84f)
                    close()
                }
                drawPath(bookmark, tint, style = Stroke(sw))
            }
            NavIcon.Speaker -> {
                val cone = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * .16f, h * .4f)
                    lineTo(w * .34f, h * .4f)
                    lineTo(w * .54f, h * .22f)
                    lineTo(w * .54f, h * .78f)
                    lineTo(w * .34f, h * .6f)
                    lineTo(w * .16f, h * .6f)
                    close()
                }
                drawPath(cone, tint, style = Stroke(sw))
                drawArc(
                    color = tint,
                    startAngle = -45f,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(w * .54f, h * .34f),
                    size = Size(w * .2f, h * .32f),
                    style = Stroke(sw)
                )
                drawArc(
                    color = tint,
                    startAngle = -50f,
                    sweepAngle = 100f,
                    useCenter = false,
                    topLeft = Offset(w * .62f, h * .22f),
                    size = Size(w * .26f, h * .56f),
                    style = Stroke(sw)
                )
            }
        }
    }
}

// ---------- Building blocks ----------
@Composable
fun T(t: String, sp: Int, w: FontWeight = FontWeight.Normal, color: Color = LocalPal.current.text,
      mod: Modifier = Modifier, align: TextAlign? = null, family: FontFamily? = null) =
    Text(t, modifier = mod, fontSize = sp.sp, fontWeight = w, color = color, textAlign = align, fontFamily = family, lineHeight = (sp * 1.3).sp)

@Composable
private fun ActionIconButton(
    icon: NavIcon,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    contentAlignment: Alignment = Alignment.Center,
    outlinedCircle: Boolean = icon == NavIcon.Back,
    circleBackground: Color? = null,
    circleBorder: Color? = null
) {
    val p = LocalPal.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val isSettings = icon == NavIcon.Settings
    val showCircle = (isSettings || outlinedCircle) && !pressed
    val background = when {
        pressed -> p.accentSurface
        isSettings -> p.card
        outlinedCircle -> circleBackground ?: p.card
        else -> Color.Transparent
    }
    val borderColor = circleBorder ?: p.outline
    Box(
        Modifier.size(48.dp)
            .then(if (showCircle) Modifier.shadow(1.dp, CircleShape) else Modifier)
            .clip(CircleShape)
            .background(background)
            .then(if (showCircle) Modifier.border(1.dp, borderColor, CircleShape) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = contentAlignment
    ) { AppIcon(icon, tint, Modifier.size(if (isSettings) 27.dp else 24.dp)) }
}

@Composable
fun Page(
    s: S,
    title: String,
    root: Boolean = false,
    bg: Color? = null,
    headerColor: Color? = null,
    titleSize: Int? = null,
    titleFamily: FontFamily? = null,
    contentTopSpacing: Dp = 16.dp,
    circleBackButton: Boolean = true,
    brandHeader: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = LocalPal.current
    val pageInset = SpacingPage
    Column(Modifier.fillMaxSize().background(bg ?: p.bg).verticalScroll(rememberScrollState()).padding(horizontal = pageInset, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            if (!root) {
                ActionIconButton(
                    NavIcon.Back,
                    "Navigate back",
                    headerColor ?: p.text,
                    onClick = { s.back() },
                    outlinedCircle = circleBackButton
                )
                Spacer(Modifier.width(if (circleBackButton) 12.dp else 4.dp))
            }
            if (brandHeader) {
                Box(Modifier.weight(1f).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) {
                    val backing = if (p.bg.luminance() < 0.25f) {
                        Modifier.background(SurfaceLight, RoundedCornerShape(10.dp)).padding(6.dp)
                    } else Modifier
                    Image(
                        painter = painterResource(R.drawable.openshelf_logo),
                        contentDescription = title,
                        modifier = Modifier.widthIn(max = 180.dp).fillMaxWidth().height(82.dp).then(backing)
                    )
                }
            } else {
                T(title, if (root) (titleSize ?: 32) else (titleSize ?: 24), FontWeight.Bold, headerColor ?: p.text, mod = Modifier.weight(1f), family = titleFamily)
            }
            if (root) {
                ActionIconButton(NavIcon.Settings, "Settings", p.accent, onClick = { s.go(Route.Settings) })
            }
        }
        Spacer(Modifier.height(contentTopSpacing.coerceAtLeast(8.dp)))
        content()
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun Card(mod: Modifier = Modifier, bg: Color? = null, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    val m = mod.fillMaxWidth().shadow(2.dp, ShapeCard).clip(ShapeCard).background(bg ?: p.card)
    Column((if (onClick != null) m.clickable(role = Role.Button, onClick = onClick) else m).padding(if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) 12.dp else 16.dp), content = content)
}

@Composable
fun Btn(
    text: String,
    primary: Boolean = false,
    tint: Color? = null,
    backgroundColor: Color? = null,
    pressedColor: Color? = null,
    textColor: Color? = null,
    pressedTextColor: Color? = null,
    outlineColor: Color? = null,
    enabled: Boolean = true,
    mod: Modifier = Modifier,
    fillWidth: Boolean = true,
    contentAlignment: Alignment = Alignment.CenterStart,
    contentPadding: Dp = 16.dp,
    contentVerticalPadding: Dp = 12.dp,
    minHeight: Dp = 52.dp,
    textSize: Int = 17,
    trailingIcon: NavIcon? = null,
    onClick: () -> Unit
) {
    val p = LocalPal.current
    val actionColor = tint ?: p.accent
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val restingBackground = if (!enabled) p.card else backgroundColor ?: if (primary) actionColor else p.card
    val downColor = pressedColor ?: if (primary) {
        Color(actionColor.red * 0.78f, actionColor.green * 0.78f, actionColor.blue * 0.78f, actionColor.alpha)
    } else p.accentSurface
    val buttonBackground = if (enabled && pressed) downColor else restingBackground
    val buttonForeground = when {
        !enabled -> p.muted
        pressed && pressedTextColor != null -> pressedTextColor
        primary -> p.accentContent
        textColor != null -> textColor
        else -> actionColor
    }
    val buttonModifier = if (fillWidth) mod.fillMaxWidth() else mod
    Box(
        buttonModifier.heightIn(min = minHeight.coerceAtLeast(48.dp)).shadow(2.dp, ShapeControl).clip(ShapeControl)
            .background(buttonBackground)
            .then(if (outlineColor != null) Modifier.border(1.dp, outlineColor, ShapeControl) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = text; if (!enabled) disabled() }
            .padding(horizontal = contentPadding, vertical = contentVerticalPadding),
        contentAlignment = contentAlignment
    ) {
        if (trailingIcon == null) {
            T(text, textSize, FontWeight.SemiBold, buttonForeground)
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T(text, textSize, FontWeight.SemiBold, buttonForeground)
                Spacer(Modifier.width(8.dp))
                AppIcon(trailingIcon, buttonForeground, Modifier.size(18.dp))
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun Chips(items: List<String>, sel: String, onSel: (String) -> Unit) {
    val p = LocalPal.current
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach {
            val selected = it == sel
            val chipBackground = if (selected) p.accent else p.card
            val chipForeground = if (selected) p.accentContent else p.accent
            Box(
                Modifier.widthIn(min = 64.dp).heightIn(min = 48.dp).shadow(2.dp, ShapeControl).clip(ShapeControl)
                    .background(chipBackground)
                    .clickable(interactionSource = null, indication = null, role = Role.Tab, onClick = { onSel(it) })
                    .semantics { contentDescription = "$it${if (selected) ", selected" else ""}" }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) { T(it, 15, if (selected) FontWeight.Bold else FontWeight.Medium, chipForeground) }
        }
    }
}

@Composable
fun Cover(b: Book, mod: Modifier, fs: Int = 22, allowLargePreview: Boolean = false) {
    Box(mod.clip(RoundedCornerShape(12.dp)).background(b.color)) {
      Row(Modifier.matchParentSize()) {
        Box(Modifier.width(5.dp).fillMaxHeight().background(Color(0x22000000)))
        Column(Modifier.fillMaxSize().padding(horizontal = (fs * 0.6).dp, vertical = (fs * 0.6).dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1B2F29)))
            if (fs <= 12) {
                AppIcon(NavIcon.Library, Color(0xFF1B2F29), Modifier.size(24.dp).align(Alignment.CenterHorizontally))
                Text(b.fmt, fontSize = 9.sp, color = Color(0xFF1B2F29), maxLines = 1)
            } else {
                Text(b.title, fontSize = fs.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF1B2F29), maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(b.author.uppercase(), fontSize = maxOf(fs / 2, 9).sp, color = Color(0xFF1B2F29), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF1B2F29)))
        }
    }
        val offer = b.offer ?: featuredOffers.firstOrNull { it.title == b.title }
        val image = when (offer?.source) {
            "archive" -> "https://archive.org/services/img/${offer.editionId}"
            "gutendex" -> "https://www.gutenberg.org/cache/epub/${offer.editionId}/pg${offer.editionId}.cover.medium.jpg"
            else -> null
        }
        val context = LocalContext.current
        val saved = ConnectedShelf.get(context).records.firstOrNull { it.key == offer?.key && it.status == "ready" }
        val thumbnail by produceState<android.graphics.Bitmap?>(null, saved?.path, allowLargePreview) {
            value = null
            if (saved != null && (!needsManualPreview(saved) || allowLargePreview)) value = withContext(Dispatchers.IO) { bookWork { bookThumbnail(saved) } }
        }
        val localImage = thumbnail
        if (localImage != null) Image(localImage.asImageBitmap(), null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        else if (image != null) coil.compose.AsyncImage(
            model = image, contentDescription = null, modifier = Modifier.matchParentSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
    }
}

@Composable
fun Progress(v: Float) {
    val p = LocalPal.current
    val displayedProgress by animateFloatAsState(
        targetValue = v.coerceIn(0f, 1f),
        animationSpec = if (LocalMotionEnabled.current) tween(180) else snap(),
        label = "progress"
    )
    Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(p.accentSurface)) {
        Box(Modifier.fillMaxWidth(displayedProgress).fillMaxHeight().background(p.accent))
    }
}

@Composable
private fun ReaderPageButton(
    label: String,
    icon: NavIcon,
    enabled: Boolean,
    appPalette: Pal,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val background = when {
        !enabled -> appPalette.bg
        pressed -> appPalette.accent
        else -> Color.Transparent
    }
    val foreground = when {
        !enabled -> appPalette.muted
        pressed -> appPalette.accentContent
        else -> appPalette.text
    }
    val border = if (!enabled) appPalette.muted.copy(alpha = 0.45f) else appPalette.outline

    Row(
        Modifier
            .then(modifier)
            .heightIn(min = 48.dp)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, border, CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = "$label page"
                if (!enabled) disabled()
            }
            .padding(horizontal = 6.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon == NavIcon.ChevronLeft) {
            AppIcon(icon, foreground, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = foreground,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            softWrap = false
        )
        if (icon == NavIcon.ChevronRight) {
            Spacer(Modifier.width(6.dp))
            AppIcon(icon, foreground, Modifier.size(16.dp))
        }
    }
}

@Composable
fun Note(title: String, body: String) {
    val p = LocalPal.current
    Card(bg = p.accentSurface) { T(title, 18, FontWeight.Bold, p.accent); Spacer(Modifier.height(4.dp)); T(body, 15, color = p.accent) }
}

@Composable
fun Foot(t: String) = T(t, 14, color = LocalPal.current.muted, mod = Modifier.padding(vertical = 8.dp))

// ---------- Screens ----------
@Composable
fun Screen(s: S, route: Route = s.cur) = when (route) {
    Route.Home -> HomeScreen(s)
    Route.Search -> SearchScreen(s)
    Route.Browse -> BrowseScreen(s)
    Route.Details -> DetailsScreen(s)
    Route.Downloads -> DownloadsScreen(s)
    Route.Library -> LibraryScreen(s)
    Route.Reader -> ReaderScreen(s)
    Route.Collections -> CollectionsScreen(s)
    Route.NewCol -> NewColScreen(s)
    Route.EditCol -> EditColScreen(s)
    Route.AddColBooks -> AddCollectionBooksScreen(s)
    Route.Share -> ShareScreen(s)
    Route.Nearby -> NearbyScreen(s)
    Route.Preview -> PreviewScreen(s)
    Route.Settings -> SettingsScreen(s)
}

@Composable
fun HomeScreen(s: S) = Page(
    s,
    "OpenShelf",
    root = true,
    titleSize = 36,
    titleFamily = FontFamily.Serif,
    contentTopSpacing = 0.dp,
    brandHeader = true
) {
    val p = LocalPal.current
    T("Free to discover. Yours to keep.", 18, color = p.muted)
    Spacer(Modifier.height(20.dp))
    Row(
        Modifier.fillMaxWidth().clip(ShapeControl).background(p.card).border(1.dp, p.outline, ShapeControl)
            .clickable(role = Role.Button, onClick = { s.go(Route.Search) })
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(NavIcon.Search, p.muted, Modifier.size(24.dp)); Spacer(Modifier.width(12.dp))
        Text(s.query.ifBlank { "Search books, authors, subjects" }, fontSize = 16.sp,
            color = if (s.query.isBlank()) p.muted else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
    }
    Spacer(Modifier.height(24.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Btn("Nearby sharing") { s.activeCollectionId = null; s.go(Route.Nearby) }
    var importing by remember { mutableStateOf(false) }
    Btn("Open shared reading list") { importing = !importing }
    if (importing) {
        var link by remember { mutableStateOf("") }
        fun preview(text: String) {
            s.preview = runCatching { CollectionLinks.decode(text.trim(),setOf("gutendex","archive","openstax","standardebooks","greenteapress","googlebooks")) }.getOrNull()
            s.previewError = if (s.preview == null) "Invalid reading list. Paste the complete OpenShelf link." else ""
            s.go(Route.Preview)
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) s.scope.launch {
                val text = withContext(Dispatchers.IO) {
                    runCatching { s.data.context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                        val chars = CharArray(8193)
                        val out = StringBuilder()
                        while (out.length < chars.size) {
                            val n = reader.read(chars,0,chars.size-out.length)
                            if (n < 0) break
                            out.append(chars,0,n)
                        }
                        out.toString()
                    } }.getOrNull()
                }
                preview(text.orEmpty())
            }
        }
        androidx.compose.material3.OutlinedTextField(value = link,onValueChange = { link = it.take(8192) },label = { Text("Paste OpenShelf link") })
        Btn("Preview list", enabled = link.isNotBlank()) { preview(link) }
        Btn("Open text file") { picker.launch(arrayOf("text/plain", "application/octet-stream")) }
    }
    }
    Spacer(Modifier.height(16.dp))
    T("Browse by subject", 20, FontWeight.Bold)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Classics", "Adventure", "Fantasy", "Mystery", "Biography", "History").forEach { subject ->
            Btn(subject, fillWidth = false) { s.browseSubject(subject) }
        }
    }
    Spacer(Modifier.height(20.dp))
    T("My library", 22, FontWeight.Bold)
    if (s.downloadedBooks.isEmpty()) {
        Foot("Your library is empty. Search for a book to download.")
    } else {
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            s.downloadedBooks.take(3).forEach { book ->
                key(s.offer(book).key) { LibraryPreview(s, book) }
            }
            Btn("View library") { s.goTab(Route.Library) }
        }
    }
}

@Composable
fun BrowseScreen(s: S) = SearchScreen(s, subject = s.browseTitle)

@Composable
private fun CompactAction(label: String, enabled: Boolean = true, description: String = label, onClick: () -> Unit) {
    val p = LocalPal.current
    androidx.compose.material3.TextButton(onClick = onClick, enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description }) {
        T(label, 14, FontWeight.SemiBold, if (enabled) p.accent else p.muted)
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun SearchFilterRow(label: String, options: List<String>, selected: String, onSelect: (String) -> Unit) {
    val p = LocalPal.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        T(label, 13, FontWeight.SemiBold, color = p.muted)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.forEach { option ->
                val active = option == selected
                val shape = RoundedCornerShape(12.dp)
                Box(Modifier.heightIn(min = 48.dp).clip(shape)
                    .background(if (active) p.accent else p.card)
                    .border(1.dp, if (active) p.accent else p.outline, shape)
                    .clickable(role = Role.Tab) { onSelect(option) }
                    .semantics { stateDescription = if (active) "Selected" else "Not selected" }
                    .padding(horizontal = 14.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
                    T(option, 14, if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) p.accentContent else p.accent)
                }
            }
        }
    }
}

@Composable
private fun SearchBookCard(title: String, author: String, source: String,
    cover: @Composable () -> Unit, onDetails: () -> Unit, modifier: Modifier = Modifier,
    action: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(16.dp)
    Row(modifier.fillMaxWidth().clip(shape).background(p.card).border(1.dp, p.outline, shape)
        .clickable(role = Role.Button, onClick = onDetails).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
        cover()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = p.text,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (author.isNotBlank()) Text(author, fontSize = 14.sp, color = p.muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            T(source, 12, color = p.muted)
            action()
        }
    }
}

@Composable
fun SearchScreen(s: S, subject: String? = null) {
    val filter = if (subject == null) s.filter else s.browseFilter
    val setFilter: (String) -> Unit = { if (subject == null) s.filter = it else s.browseFilter = it }
    val p = LocalPal.current
    var history by remember { mutableStateOf(s.data.history.entries()) }
    var editingHistory by remember { mutableStateOf<String?>(null) }
    var clearHistory by remember { mutableStateOf(false) }
    var showSources by remember { mutableStateOf(false) }
    var googlePreview by remember { mutableStateOf<BookDiscovery?>(null) }
    googlePreview?.let { book -> GoogleBookDialog(book) { googlePreview = null } }
    LaunchedEffect(Unit) {
        s.data.history.initialize(s.data.backend.library.recent())
        history = s.data.history.entries()
    }
    var voiceError by remember { mutableStateOf("") }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { s.query = it.take(150) }
    }
    val query = subject ?: s.query.trim()
    val mode = if (subject != null || s.searchCategory) SearchMode.CATEGORY else SearchMode.TITLE_OR_AUTHOR
    var attempt by remember(query, mode) { mutableIntStateOf(0) }
    var remote by remember(query, mode, attempt) { mutableStateOf(emptyList<Book>()) }
    var discoveries by remember(query, mode, attempt) { mutableStateOf(emptyList<BookDiscovery>()) }
    var archiveMore by remember(query, mode, attempt) { mutableStateOf(false) }
    var status by remember(query, mode, attempt) { mutableStateOf("") }
    var retryAvailable by remember(query, mode, attempt) { mutableStateOf(false) }
    var searching by remember(query, mode, attempt) { mutableStateOf(query.isNotBlank()) }
    LaunchedEffect(query, mode, attempt) {
        remote = emptyList()
        status = ""
        if (query.isNotBlank()) {
            val response = try {
                val matches = localSearch(query, mode)
                if (matches.isNotEmpty()) {
                    s.data.backend.rememberBooks(matches)
                    s.register(matches)
                }
                status = "Searching…"
                if (attempt == 0 && subject == null) delay(900)
                s.data.history.add("${mode.name}:$query")
                history = s.data.history.entries()
                s.data.backend.search(query, mode, force = attempt > 0, onDiscoveries = { discoveries = it }) { partial ->
                    s.register(partial)
                    remote = (partial.map { it.displayBook() } + remote).distinctBy { s.offer(it).key }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "Unable to search. Check the connection and available storage."
                retryAvailable = true
                searching = false
                return@LaunchedEffect
            }
            s.register(response.books)
            remote = response.books.map { it.displayBook() }
            discoveries = response.discoveries
            archiveMore = response.archiveHasMore
            status = buildList {
                if (response.cachedAt != null) add("Showing saved search results.")
                addAll(response.failedSources)
            }.joinToString("\n")
            retryAvailable = response.failedSources.isNotEmpty()
            searching = false
        }
    }
    val local = remember(query, mode) { localSearch(query, mode) }
    val savedMatches by remember(s, query, mode) {
        derivedStateOf {
            if (mode == SearchMode.TITLE_OR_AUTHOR && query.isNotBlank())
                s.known.filter { book ->
                    val offer = s.offer(book)
                    CatalogPolicy.activeSource(offer.source) &&
                        (offer.source != "archive" || s.data.records.any { it.key == offer.key && it.status == "ready" }) &&
                        CatalogPolicy.searchTermsMatch(query, "${book.title} ${book.author}")
                }
            else emptyList()
        }
    }
    var requested by remember(query, mode, attempt) { mutableIntStateOf(1) }
    var completed by remember(query, mode, attempt) { mutableIntStateOf(1) }
    var hasMore by remember(query, mode, attempt, archiveMore) { mutableStateOf(archiveMore) }
    var extraError by remember(query, mode, attempt) { mutableStateOf("") }
    var extra by remember(query, mode, attempt) { mutableStateOf(emptyList<Book>()) }
    LaunchedEffect(query, mode, attempt, requested) {
        if (requested > completed) {
            try {
                val (found, more) = s.data.backend.archivePage(query, mode, requested)
                s.register(found)
                extra = extra + found.map { it.displayBook() }
                completed = requested
                hasMore = more
                extraError = ""
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { requested = completed; extraError = "Internet Archive could not load this page. Try again." }
        }
    }
    val pending = searching || requested != completed
    var showUnavailable by remember(query, mode, filter, attempt) { mutableStateOf(false) }
    val readyKeys = s.data.records.filter { it.status == "ready" }.map { it.key }.toSet()
    val isAvailable: (Book) -> Boolean = { book ->
        val offer = s.offer(book)
        offer.canDownload || offer.key in readyKeys
    }
    val res = (remote + extra + local.map { it.displayBook() } + savedMatches).distinctBy { s.offer(it).key }
        .filter { filter == "All" || it.fmt == filter }
        .let { results -> rankSearchResults(results, query,
            group = { searchGroup(it.fmt, isAvailable(it)) }, title = { it.title }, author = { it.author },
            source = { s.offer(it).source }) }
    val shownDiscoveries = if (filter == "All") discoveries
        .let { rankSearchResults(it, query, group = { if (it.embeddable) 2 else 3 }, title = { book -> book.title }, author = { book -> book.author }) } else emptyList()
    val sections = searchSections(res, pending, showUnavailable, isAvailable)
    val discoverySections = searchSections(shownDiscoveries, pending, showUnavailable) { it.embeddable }
    // Defer previews too, so they never precede a later-arriving downloadable file.
    val previews = if (pending) emptyList() else discoverySections.available
    val unavailableCount = sections.unavailableCount + discoverySections.unavailableCount
    if (showSources) {
        androidx.compose.material3.AlertDialog(onDismissRequest = { showSources = false }, containerColor = p.card,
            title = { T("Catalog status", 20, FontWeight.Bold) },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                T(listOf(status, extraError).filter { it.isNotBlank() }.joinToString("\n").ifBlank { "All available sources are ready." }, 14, color = p.muted)
                T(SelectedCatalogs.status, 13, color = p.muted)
            } },
            confirmButton = { if (retryAvailable || extraError.isNotBlank()) CompactAction("Retry") { showSources = false; if (extraError.isNotBlank()) { extraError = ""; requested = completed + 1 } else attempt++ } else CompactAction("Done") { showSources = false } },
            dismissButton = { if (retryAvailable || extraError.isNotBlank()) CompactAction("Close") { showSources = false } })
    }
    editingHistory?.let { entry ->
        var draft by remember(entry) { mutableStateOf(entry.substringAfter(':')) }
        androidx.compose.material3.AlertDialog(onDismissRequest = { editingHistory = null }, containerColor = p.card,
            title = { T("Edit search", 20, FontWeight.Bold) },
            text = { androidx.compose.material3.OutlinedTextField(draft, { draft = it.take(150) }, singleLine = true, label = { T("Search term", 14) }) },
            confirmButton = { CompactAction("Save", enabled = draft.isNotBlank()) { s.data.history.rename(entry, draft); history = s.data.history.entries(); editingHistory = null } },
            dismissButton = { CompactAction("Cancel") { editingHistory = null } })
    }
    if (clearHistory) androidx.compose.material3.AlertDialog(onDismissRequest = { clearHistory = false }, containerColor = p.card,
        title = { T("Clear search history?", 20, FontWeight.Bold) }, text = { T("Saved books and search results will not be deleted.", 14) },
        confirmButton = { CompactAction("Clear") { s.data.history.clear(); history = emptyList(); clearHistory = false } },
        dismissButton = { CompactAction("Cancel") { clearHistory = false } })
    Column(Modifier.fillMaxSize().background(p.bg).padding(horizontal = SpacingPage)) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIconButton(NavIcon.Back, "Navigate back", p.text, onClick = { s.back() })
            Spacer(Modifier.width(12.dp))
            T(subject ?: "Search", 24, FontWeight.Bold, mod = Modifier.weight(1f))
            if (query.isNotBlank()) ActionIconButton(NavIcon.Info, "Catalog status", p.muted, onClick = { showSources = true })
        }
        if (subject == null) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(ShapeControl).background(p.card)
                .border(1.dp, p.outline, ShapeControl).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                AppIcon(NavIcon.Search, p.muted, Modifier.size(24.dp)); Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = s.query,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    onValueChange = { s.query = it.take(150) },
                    singleLine = true,
                    textStyle = TextStyle(fontSize = 16.sp, color = p.text),
                    cursorBrush = SolidColor(p.text),
                    modifier = Modifier.weight(1f).semantics { contentDescription = "Search books by title, author, or subject" },
                    decorationBox = { inner -> Box(contentAlignment = Alignment.CenterStart) {
                        if (s.query.isEmpty()) Text("Search books, authors, subjects", fontSize = 16.sp,
                            color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    } }
                )
                if (s.query.isNotEmpty()) androidx.compose.material3.IconButton(
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Clear search" },
                    onClick = { s.query = "" }) {
                    Canvas(Modifier.size(24.dp)) {
                        drawLine(p.accent, Offset(size.width * .28f, size.height * .28f), Offset(size.width * .72f, size.height * .72f), 2.dp.toPx())
                        drawLine(p.accent, Offset(size.width * .72f, size.height * .28f), Offset(size.width * .28f, size.height * .72f), 2.dp.toPx())
                    }
                }
                androidx.compose.material3.IconButton(modifier = Modifier.size(48.dp).semantics { contentDescription = "Voice search" }, onClick = {
                    voiceError = ""
                    try {
                        voice.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM))
                    } catch (_: android.content.ActivityNotFoundException) {
                        voiceError = "Voice search is unavailable on this device."
                    }
                }) {
                    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                        val w = size.width
                        drawRoundRect(p.accent, Offset(w*.38f,w*.08f), Size(w*.24f,w*.51f), androidx.compose.ui.geometry.CornerRadius(w*.12f))
                        drawArc(p.accent,0f,180f,false,Offset(w*.22f,w*.25f),Size(w*.56f,w*.49f),style=Stroke(w*.08f))
                        drawLine(p.accent,Offset(w*.5f,w*.73f),Offset(w*.5f,w*.9f),w*.08f)
                        drawLine(p.accent,Offset(w*.34f,w*.9f),Offset(w*.66f,w*.9f),w*.08f)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        LaunchedEffect(query, mode, filter) { listState.scrollToItem(0) }
        LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "search-options") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (subject == null) {
                        SearchFilterRow("Search by", listOf("Title or author", "Subject"),
                            if (s.searchCategory) "Subject" else "Title or author") { s.searchCategory = it == "Subject" }
                    }
                    SearchFilterRow("Format", listOf("All", "PDF", "EPUB"), filter, setFilter)
                    if (subject == null && query.isEmpty() && history.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            T("Recent searches", 17, FontWeight.Bold, mod = Modifier.weight(1f))
                            CompactAction("Clear all") { clearHistory = true }
                        }
                        Column(Modifier.fillMaxWidth().clip(ShapeControl).background(p.card).padding(horizontal = 12.dp)) {
                            history.forEachIndexed { index, entry ->
                                if (index > 0) androidx.compose.material3.HorizontalDivider(color = p.muted.copy(alpha = .18f))
                                var menu by remember(entry) { mutableStateOf(false) }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).heightIn(min = 52.dp).clickable {
                                        s.searchCategory = entry.startsWith("CATEGORY:"); s.query = entry.substringAfter(':'); focusManager.clearFocus()
                                    }.padding(vertical = 8.dp), verticalArrangement = Arrangement.Center) {
                                        Text(entry.substringAfter(':'), fontSize = 16.sp, color = p.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        T(if (entry.startsWith("CATEGORY:")) "Subject" else "Title or author", 12, color = p.muted)
                                    }
                                    Box {
                                        CompactAction("⋮", description = "Options for ${entry.substringAfter(':')}") { menu = true }
                                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }, modifier = Modifier.background(p.card)) {
                                            DropdownMenuItem(text = { T("Edit", 15) }, onClick = { menu = false; editingHistory = entry })
                                            DropdownMenuItem(text = { T("Remove", 15) }, onClick = { menu = false; s.data.history.remove(entry); history = s.data.history.entries() })
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    if (voiceError.isNotBlank()) Foot(voiceError)
                }
            }
            if (query.isNotEmpty()) {
                item(key = "search-status") {
                    Column {
                        val count = sections.available.size
                        T("$count available book${if (count != 1) "s" else ""}${if (pending) " so far" else ""}", 15, color = p.muted)
                        Spacer(Modifier.height(8.dp))
                        if (pending) {
                            Foot("Looking for downloadable books…")
                        } else if (res.isEmpty() && shownDiscoveries.isEmpty()) {
                            Card(bg = p.card) {
                                T("No matching books", 18, FontWeight.Bold)
                                Spacer(Modifier.height(4.dp))
                                T(if (retryAvailable) "Some online sources are unavailable. Try another title or check catalog status."
                                    else "Try another title, author, or format.", 14, color = p.muted)
                                Spacer(Modifier.height(4.dp))
                                if (subject == null) CompactAction("Clear search and filters") { s.query = ""; setFilter("All"); s.searchCategory = false }
                                else if (filter != "All") CompactAction("Show all formats") { setFilter("All") }
                                else CompactAction("Retry") { attempt++ }
                            }
                        } else if (count == 0) {
                            Foot(if (retryAvailable || extraError.isNotBlank())
                                "No downloadable books found yet. Some sources could not be reached."
                                else if (hasMore) "No downloadable books on this page. Load more results to continue."
                                else "No downloadable books found. Try another title or format.")
                        }
                    }
                }
                items(sections.available, key = { s.offer(it).key }) { b ->
                    val offer = s.offer(b)
                    val ready = s.data.records.any { it.key == offer.key && it.status == "ready" }
                    val details = { s.sel = b; s.page = 0; s.go(Route.Details) }
                    SearchBookCard(b.title, b.author, b.source, cover = {
                        Cover(b, Modifier.width(68.dp).height(100.dp), 11)
                    }, onDetails = details) {
                        if (ready) CompactAction("Open book") { s.openBook(b) }
                        else if (offer.canDownload) CompactAction("Download ${b.fmt}") { s.download(b) }
                        else { if (offer.source != "archive") T("Rights not verified", 13, color = p.muted); T("Download unavailable", 14, color = p.muted) }
                    }
                }
                if (hasMore && !searching) item(key = "archive-more") {
                    CompactAction(if (requested == completed) "More from Internet Archive" else "Loading more…", enabled = requested == completed) { requested++ }
                }
                if (previews.isNotEmpty()) {
                    items(previews, key = { "discovery:${it.id}" }) { book ->
                        SearchBookCard(book.title, book.author, "Google Books", cover = {
                            Box(Modifier.width(68.dp).height(100.dp).clip(RoundedCornerShape(12.dp)).background(p.accentSurface),
                                contentAlignment = Alignment.Center) {
                                AppIcon(NavIcon.Library, p.accent, Modifier.size(28.dp))
                                book.coverUrl?.let { image -> coil.compose.AsyncImage(model = image,
                                    contentDescription = null, modifier = Modifier.matchParentSize(),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                            }
                        }, onDetails = { googlePreview = book }) {
                            T("Download rights not verified", 13, color = p.muted)
                            if (book.embeddable) CompactAction("Preview") { googlePreview = book }
                            else T("Download unavailable", 14, color = p.muted)
                        }
                    }
                }
                if (unavailableCount > 0) item(key = "unavailable-toggle") {
                    CompactAction(if (showUnavailable) "Hide unavailable books ($unavailableCount)"
                        else "Show unavailable books ($unavailableCount)") { showUnavailable = !showUnavailable }
                }
                items(discoverySections.unavailable, key = { "discovery:${it.id}" }) { book ->
                    SearchBookCard(book.title, book.author, "Google Books", cover = {
                        Box(Modifier.width(68.dp).height(100.dp).clip(RoundedCornerShape(12.dp)).background(p.accentSurface),
                            contentAlignment = Alignment.Center) {
                            AppIcon(NavIcon.Library, p.accent, Modifier.size(28.dp))
                            book.coverUrl?.let { image -> coil.compose.AsyncImage(model = image,
                                contentDescription = null, modifier = Modifier.matchParentSize(),
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop) }
                        }
                    }, onDetails = { googlePreview = book }) {
                        T("Download unavailable", 14, color = p.muted)
                    }
                }
                items(sections.unavailable, key = { s.offer(it).key }) { b ->
                    val offer = s.offer(b)
                    val ready = s.data.records.any { it.key == offer.key && it.status == "ready" }
                    val details = { s.sel = b; s.page = 0; s.go(Route.Details) }
                    SearchBookCard(b.title, b.author, b.source, cover = {
                        Cover(b, Modifier.width(68.dp).height(100.dp), 11)
                    }, onDetails = details) {
                        if (ready) CompactAction("Open book") { s.openBook(b) }
                        else if (offer.canDownload) CompactAction("Download ${b.fmt}") { s.download(b) }
                        else { if (offer.source != "archive") T("Rights not verified", 13, color = p.muted); T("Download unavailable", 14, color = p.muted) }
                    }
                }
                item { Foot("Gutendex · Internet Archive · OpenStax · Standard Ebooks (limited)") }
            }
        }
    }
}

@Composable
fun DetailsScreen(s: S) = Page(s, "Book details") {
    val p = LocalPal.current; val b = s.sel
    Row {
        Cover(b, Modifier.fillMaxWidth(0.30f).widthIn(max = 118.dp).aspectRatio(0.70f), 18)
        Spacer(Modifier.width(18.dp))
        Column {
            T(when {
                s.offer(b).source == "archive" && s.offer(b).rightsEvidence == "archive-public-file-v1" -> "PUBLIC FILE ACCESS"
                s.offer(b).source == "archive" && !s.offer(b).canDownload -> "DOWNLOAD UNAVAILABLE"
                s.offer(b).canDownload -> "SOURCE RIGHTS CHECKED"
                else -> "RIGHTS NOT VERIFIED"
            }, 13, FontWeight.Bold, p.accent)
            T(b.title, 28, FontWeight.Bold); T(b.author, 18, color = p.muted)
            Spacer(Modifier.height(6.dp)); T("${b.fmt} · ${b.mb}", 17, FontWeight.Bold, p.accent)
        }
    }
    Spacer(Modifier.height(24.dp))
    T("About this book", 22, FontWeight.Bold); Spacer(Modifier.height(8.dp))
    T(b.about, 18)
    Spacer(Modifier.height(24.dp))
    Card {
        T("BOOK SOURCE", 12, FontWeight.Bold, p.muted)
        T(b.source, 18, FontWeight.Medium)
        T(s.offer(b).rights, 14, color = p.muted)
    }
    Spacer(Modifier.height(16.dp))
    val ready = s.data.records.any { it.key == s.offer(b).key && it.status == "ready" }
    if (ready || s.offer(b).canDownload) {
        Btn(if (ready) "Open book" else "Download ${b.fmt}", primary = true) {
            if (ready) s.openBook(b) else s.download(b)
        }
    } else Foot(if (s.offer(b).source == "archive") "Source access restricted · Download unavailable" else "Rights not verified · Download unavailable")
    
    Spacer(Modifier.height(10.dp))
    Btn("Add to collection") { s.requestCollection(b) }
}

@Composable
fun DownloadsScreen(s: S) = Page(s, "Downloads", root = true) {
    if (s.data.error.isNotEmpty()) Foot(s.data.error)
    val queue = s.data.records.filter { it.status != "ready" }
    if (queue.isEmpty()) Foot("No active downloads.")
    val available = remember(s.data.records) { s.data.backend.storageSpace() }
    if (available != null) {
        T("Available storage: ${formatStorageBytes(available)}", 14, color = LocalPal.current.muted)
        if (available < 16L * 1024 * 1024 && queue.any { it.status != "failed" }) Foot("Phone storage is low. Free space to avoid interrupted downloads.")
        Spacer(Modifier.height(8.dp))
    }
    queue.forEach { record ->
        Card(Modifier.padding(bottom = 12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T(record.title, 20, FontWeight.Bold)
            T(record.error ?: record.status.replaceFirstChar { it.uppercase() }, 16)
            T(formatStorageBytes(record.receivedBytes) + (record.totalBytes?.takeIf { it > 0 }?.let { " / ${formatStorageBytes(it)}" } ?: " downloaded"), 14, color = LocalPal.current.muted)
            record.totalBytes?.takeIf { it > 0 }?.let { Progress((record.receivedBytes.toFloat() / it).coerceIn(0f, 1f)) }
            val book = s.known.firstOrNull { s.offer(it).key == record.key }
            if (record.status in setOf("failed", "queued", "waiting") && book != null) {
                if (s.offer(book).canDownload) Btn("Retry") { s.download(book, retry = true) }
                else Foot(if (s.offer(book).source == "archive") "Source access restricted · Download unavailable" else "Rights not verified · Download unavailable")
            }
            Btn(if (record.status == "failed") "Dismiss" else "Cancel") {
                s.scope.launch {
                    try { s.data.backend.removeDownload(record.key, queueJobId = record.systemId); s.data.refresh() }
                    catch (e: Exception) { s.data.error = e.message ?: "Could not remove download." }
                }
            }
        }
        }
    }
}

@Composable
private fun LibraryPreview(s: S, book: Book, removeLabel: String = "Delete from library",
    remove: (() -> Unit)? = null) {
    val record = s.data.records.firstOrNull { it.key == s.offer(book).key && it.status == "ready" }
    key(record?.path, s.offer(book).key) {
        val manual = record?.let { needsManualPreview(it) } == true
        var requested by remember(record?.path) { mutableStateOf(false) }
        val excerpt by produceState<String?>(null, record?.path, requested) {
            if (record != null && (!manual || requested)) value = withContext(Dispatchers.IO) {
                try { bookWork {
                    val file = File(record.path)
                    val text = if (record.format == "pdf") pdfText(s.data.context, file, 0, 512)
                        else EpubSpine.paths(file).take(4).asSequence().map {
                            android.text.Html.fromHtml(EpubSpine.chapter(file,it), android.text.Html.FROM_HTML_MODE_COMPACT).toString()
                        }.firstOrNull { it.trim().length >= 16 }.orEmpty()
                    text.replace(Regex("\\s+"), " ").trim().take(200)
                } } catch (e: CancellationException) { throw e }
                catch (_: Exception) { "" } catch (_: OutOfMemoryError) { "" }
            }
        }
        val p = LocalPal.current
        val bookKey = s.offer(book).key
        var menuOpen by remember { mutableStateOf(false) }
        Column(
            Modifier.fillMaxWidth().testTag("library-card-$bookKey")
                .shadow(1.dp, ShapeControl).clip(ShapeControl).background(p.card)
                .border(1.dp, p.outline, ShapeControl)
                .clickable(role = Role.Button) { s.openBook(book) }
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                Cover(book, Modifier.width(64.dp).height(90.dp), 11, allowLargePreview = requested)
                Column(Modifier.weight(1f).padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(book.title, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                        color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (book.author.isNotBlank()) Text(book.author, fontSize = 14.sp, lineHeight = 18.sp,
                        color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(listOfNotNull(book.fmt, record?.let { formatStorageBytes(it.receivedBytes) }).joinToString(" · "),
                        fontSize = 12.sp, lineHeight = 16.sp, color = p.muted)
                }
                Box {
                    androidx.compose.material3.IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(48.dp).semantics { contentDescription = "Book options for ${book.title}" }
                    ) { Text("⋮", color = p.muted, fontSize = 24.sp) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Add to collection", color = p.text) },
                            onClick = { menuOpen = false; s.requestCollection(book) })
                        if (remove != null) DropdownMenuItem(text = { Text(removeLabel, color = p.error) },
                            onClick = { menuOpen = false; remove() })
                    }
                }
            }
            if (!excerpt.isNullOrBlank()) {
                Text(excerpt.orEmpty(), modifier = Modifier.fillMaxWidth().testTag("library-excerpt-$bookKey"),
                    fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, color = p.muted)
            }
            if (manual && !requested) androidx.compose.material3.TextButton(
                onClick = { requested = true },
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) { Text("Load preview", color = p.accent, fontSize = 13.sp, lineHeight = 18.sp) }
            if (manual && requested && excerpt == null) T("Loading preview…", 13, color = p.muted)
            if (manual && requested && excerpt == "") T("Text preview unavailable. Open the book to read it.", 13, color = p.muted)
        }
    }
}

@Composable
fun LibraryScreen(s: S) {
    val p = LocalPal.current
    var pendingDelete by remember { mutableStateOf<Book?>(null) }
    pendingDelete?.let { book ->
        androidx.compose.material3.AlertDialog(onDismissRequest = { pendingDelete = null },
            title = { Text("Delete from library?") }, text = { Text("Remove the downloaded copy of ${book.title} from this device?") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                pendingDelete = null
                s.scope.launch {
                    try { s.data.backend.removeDownload(s.offer(book).key); s.data.refresh() }
                    catch (e: CancellationException) { throw e }
                    catch (e: Exception) { s.data.error = e.message ?: "Could not remove book." }
                }
            }) { Text("Delete") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } })
    }
    LazyColumn(Modifier.fillMaxSize().background(p.bg),
        contentPadding = PaddingValues(start = SpacingPage, end = SpacingPage, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("My library", 32, FontWeight.Bold, mod = Modifier.weight(1f), family = FontFamily.Serif)
                ActionIconButton(NavIcon.Settings, "Settings", p.accent, { s.go(Route.Settings) })
            }
            T("Good books, no connection needed.", 15, color = p.muted)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                T("Your downloaded books", 18, FontWeight.Bold, mod = Modifier.weight(1f))
                T("${s.downloadedBooks.size} ${if (s.downloadedBooks.size == 1) "book" else "books"}", 14, FontWeight.SemiBold, p.accent)
            }
            if (s.data.error.isNotEmpty()) Foot(s.data.error)
            if (s.downloadedBooks.isEmpty()) T("No books downloaded yet.", 15, color = p.muted)
        }
        items(s.downloadedBooks, key = { s.offer(it).key }) { downloaded ->
            LibraryPreview(s, downloaded) { pendingDelete = downloaded }
        }
    }
}

@Composable
fun ReaderScreen(s: S) {
    val appPalette = LocalPal.current
    val bg = appPalette.bg
    val fg = appPalette.text
    val file = s.data.records.find { it.key == s.offer(s.sel).key && it.status == "ready" }?.let { File(it.path) }
    var error by remember(file) { mutableStateOf("") }
    val pdf = s.sel.fmt.equals("PDF", true)
    var openRetry by remember(file) { mutableIntStateOf(0) }
    val readerPages by produceState<List<String>>(emptyList(), file, openRetry) {
        error = ""
        value = emptyList()
        if (file == null) error = "Download this book to start reading."
        else try {
            value = withContext(Dispatchers.IO) {
                bookWork { if (pdf) java.util.Collections.nCopies(withPdf(file) { it.pageCount.also { n -> require(n > 0) { "This PDF has no readable pages." } } }, "") else EpubSpine.paths(file) }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "This book could not be opened." }
        catch (_: OutOfMemoryError) { error = "This book needs more available memory to open." }
    }
    if (readerPages.isEmpty()) {
        Page(s, s.sel.title) {
            T(error.ifBlank { "Opening book…" }, 18)
            if (error.isNotBlank() && file != null) Btn("Retry opening book") { openRetry++ }
        }
        return
    }
    val current = s.page.coerceIn(readerPages.indices)
    LaunchedEffect(file, readerPages.size) { if (s.page != current) s.turnPage(current) }
    val marks = remember(file) { ReaderBookmarks(s, s.offer(s.sel).key, pdf) }
    LaunchedEffect(marks) { marks.load() }
    var showMarks by remember(file) { mutableStateOf(false) }
    if (showMarks) BookmarkSheet(marks, readerPages.size, current, { showMarks = false }) { n -> s.turnPage(n); showMarks = false }
    val speech = remember { ReaderSpeech(s.data.context) }
    DisposableEffect(speech) { onDispose { speech.close() } }
    var continuous by remember(file) { mutableStateOf(false) }
    val htmlCache = remember(file) { object : android.util.LruCache<Int, String>(2 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: String) = value.length * 2 + 64
    } }
    val bitmapCache = remember(file) { object : android.util.LruCache<Int, android.graphics.Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: android.graphics.Bitmap) = value.allocationByteCount
    } }
    DisposableEffect(file) { onDispose { htmlCache.evictAll(); bitmapCache.evictAll() } }
    var html by remember(file, current) { mutableStateOf(htmlCache.get(current)) }
    var bitmap by remember(file, current) { mutableStateOf(bitmapCache.get(current)) }
    var pageRetry by remember(file, current) { mutableIntStateOf(0) }
    LaunchedEffect(file, current, pageRetry) {
        error = ""
        if (file == null) return@LaunchedEffect
        try {
            if (pdf) {
                bitmap = bitmapCache.get(current) ?: withContext(Dispatchers.IO) { bookWork { pdfPage(file, current) } }.also { bitmapCache.put(current, it) }
            } else {
                html = htmlCache.get(current) ?: withContext(Dispatchers.IO) { bookWork { EpubSpine.chapter(file, readerPages[current]) } }.also { htmlCache.put(current, it) }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = e.message ?: "Could not display this page."; continuous = false }
        catch (_: OutOfMemoryError) { bitmapCache.evictAll(); htmlCache.evictAll(); error = "Not enough memory for this section. Try again."; continuous = false }
    }
    LaunchedEffect(current, continuous, html, speech.ready, speech.failed) {
        speech.stop()
        if (speech.failed) continuous = false
        if (!continuous || !speech.ready || file == null || (!pdf && html == null)) return@LaunchedEffect
        try {
            val text = withContext(Dispatchers.IO) {
                bookWork { if (pdf) pdfText(s.data.context,file,current)
                else android.text.Html.fromHtml(html.orEmpty(), android.text.Html.FROM_HTML_MODE_COMPACT).toString() }
            }
            if (text.replace("\uFFFC", "").isBlank() && current < readerPages.lastIndex) {
                s.turnPage(current + 1)
                return@LaunchedEffect
            }
            speech.read(text, s.speechRate) { success ->
                if (continuous && s.page == current) {
                    if (success && current < readerPages.lastIndex) s.turnPage(current + 1)
                    else continuous = false
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { continuous = false; speech.feedback = "This page could not be read aloud." }
        catch (_: OutOfMemoryError) { continuous = false; speech.feedback = "Not enough memory to read this page aloud." }
    }
    val readerFonts = remember {
        listOf(
            Triple("Arial", FontFamily.SansSerif, 0.sp to FontWeight.Normal),
            Triple("Times New Roman", FontFamily.Serif, (-0.25).sp to FontWeight.Normal),
            Triple("Verdana", FontFamily.SansSerif, 0.55.sp to FontWeight.Normal),
            Triple("Georgia", FontFamily.Serif, 0.35.sp to FontWeight.Medium),
            Triple("Courier New", FontFamily.Monospace, 0.sp to FontWeight.Normal)
        )
    }
    val activeFont = readerFonts.firstOrNull { it.first == s.readFont } ?: readerFonts[1]
    val activeFontFamily = activeFont.second
    val activeFontSpacing = activeFont.third.first

    Column(
        Modifier.fillMaxSize().background(bg)
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = SpacingPage, vertical = 8.dp)
        ) {
            val readerBackBg = appPalette.card
            val readerBackBorder = appPalette.outline
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ActionIconButton(
                    NavIcon.Back,
                    "Navigate back",
                    fg,
                    onClick = { s.back() },
                    outlinedCircle = true,
                    circleBackground = readerBackBg,
                    circleBorder = readerBackBorder
                )
                Spacer(Modifier.width(12.dp))
                Text(s.sel.title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    color = fg, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                BookmarkQuickAction(marks, current)
                ActionIconButton(NavIcon.Library, "Bookmarks (${marks.rows.size})", appPalette.accent, { showMarks = true }, outlinedCircle = false)
            }
            if (marks.error.isNotEmpty() && !showMarks) Foot(marks.error)
            if (s.data.error.isNotEmpty()) Foot(s.data.error)
            Spacer(Modifier.height(4.dp))
            T(if (pdf) "PDF page" else "EPUB chapter", 14, color = fg.copy(alpha = 0.76f))
            Spacer(Modifier.height(12.dp))

            if (error.isNotBlank()) { Foot(error); Btn("Retry page") { pageRetry++ } }
            else if ((pdf && bitmap == null) || (!pdf && html == null)) T("Loading…", 15, color = appPalette.muted)
            if (pdf) {
                key(current) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        bitmap?.let { Image(it.asImageBitmap(), "Page ${current + 1}", Modifier.fillMaxWidth().aspectRatio(it.width.toFloat()/it.height)) }
                    }
                }
            } else if (file != null && html != null) {
                key(file) { EpubView(file, readerPages[current], html.orEmpty(), s, Modifier.weight(1f).fillMaxWidth()) }
            }
        }

        val dockShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .shadow(10.dp, dockShape)
                .clip(dockShape)
                .background(appPalette.card)
                .padding(horizontal = SpacingPage, vertical = 8.dp)
        ) {
        if (s.readerControlsExpanded) {
            Column(Modifier.fillMaxWidth().heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * 0.38f)
                .verticalScroll(rememberScrollState()).background(appPalette.card)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    T("Reader controls", 17, FontWeight.Bold, appPalette.text, Modifier.weight(1f))
                    Box(
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(appPalette.bg)
                            .border(1.dp, appPalette.outline, CircleShape)
                            .clickable(interactionSource = null, indication = null, role = Role.Button) {
                                s.readerControlsExpanded = false
                            }
                            .semantics { contentDescription = "Minimize reader controls" },
                        contentAlignment = Alignment.Center
                    ) { AppIcon(NavIcon.ChevronDown, appPalette.text, Modifier.size(20.dp)) }
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column {
                        T("Text size", 13, FontWeight.SemiBold, appPalette.muted)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            Modifier
                                .heightIn(min = 48.dp)
                                .clip(CircleShape)
                                .background(appPalette.bg)
                                .border(1.dp, appPalette.outline, CircleShape)
                                .padding(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("A−", "A+").forEachIndexed { index, label ->
                                if (index == 1) {
                                    T(
                                        "${s.size}",
                                        16,
                                        FontWeight.Bold,
                                        appPalette.text,
                                        mod = Modifier.padding(horizontal = 10.dp)
                                    )
                                }
                                val interactionSource = remember { MutableInteractionSource() }
                                val pressed by interactionSource.collectIsPressedAsState()
                                Box(
                                    Modifier
                                        .size(38.dp)
                                        .shadow(1.dp, CircleShape)
                                        .clip(CircleShape)
                                        .background(if (pressed) appPalette.accentSurface else appPalette.card)
                                        .border(1.dp, appPalette.outline, CircleShape)
                                        .clickable(interactionSource = interactionSource, indication = null, role = Role.Button) {
                                            s.size = if (index == 0) maxOf(12, s.size - 1) else minOf(30, s.size + 1)
                                        }
                                        .semantics {
                                            contentDescription = if (index == 0) "Decrease reading text size" else "Increase reading text size"
                                        },
                                    contentAlignment = Alignment.Center
                                ) { T(label, 14, FontWeight.Bold, appPalette.accent) }
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        T("Font", 13, FontWeight.SemiBold, appPalette.muted)
                        Spacer(Modifier.height(6.dp))
                        var fontMenuExpanded by remember { mutableStateOf(false) }
                        Box(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .background(appPalette.bg)
                                    .border(1.dp, appPalette.outline, CircleShape)
                                    .clickable(role = Role.Button) { fontMenuExpanded = true }
                                    .semantics { contentDescription = "Change font: ${s.readFont}" }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = s.readFont,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = appPalette.text,
                                    fontFamily = activeFontFamily,
                                    letterSpacing = activeFontSpacing,
                                    maxLines = 1
                                )
                                Spacer(Modifier.width(6.dp))
                                AppIcon(NavIcon.ChevronDown, appPalette.text, Modifier.size(18.dp))
                            }
                            DropdownMenu(
                                expanded = fontMenuExpanded,
                                onDismissRequest = { fontMenuExpanded = false },
                                containerColor = appPalette.card
                            ) {
                                readerFonts.forEach { (fontName, family, style) ->
                                    val selected = s.readFont == fontName
                                    DropdownMenuItem(
                                        text = {
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = fontName,
                                                    modifier = Modifier.weight(1f),
                                                    fontSize = 15.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else style.second,
                                                    color = if (selected) appPalette.accent else appPalette.text,
                                                    fontFamily = family,
                                                    letterSpacing = style.first
                                                )
                                                if (selected) {
                                                    Spacer(Modifier.width(12.dp))
                                                    AppIcon(NavIcon.Check, appPalette.accent, Modifier.size(16.dp))
                                                }
                                            }
                                        },
                                        onClick = {
                                            s.readFont = fontName
                                            fontMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                T("Appearance · shared with the app", 14, FontWeight.SemiBold, appPalette.muted)
                Spacer(Modifier.height(6.dp))
                Chips(listOf("System", "Light", "Sepia", "Dark"), s.theme) { s.theme = it }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth()) {
                    val aloudActive = continuous
                    val aloudBg = if (aloudActive) appPalette.accent else appPalette.card
                    val aloudFg = if (aloudActive) appPalette.accentContent else appPalette.text
                    Row(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(CircleShape)
                            .background(aloudBg)
                            .then(
                                if (!aloudActive) Modifier.border(1.dp, appPalette.outline, CircleShape)
                                else Modifier
                            )
                            .clickable(role = Role.Button) {
                                continuous = !continuous
                                if (!continuous) speech.stop()
                            }
                            .semantics { contentDescription = "Read aloud" }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(NavIcon.Speaker, aloudFg, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        T(if (continuous) "Stop reading" else "Read aloud", 15, FontWeight.SemiBold, aloudFg)
                    }
                }
                AnimatedVisibility(
                    visible = speech.feedback.isNotEmpty(),
                    enter = if (LocalMotionEnabled.current) fadeIn(tween(180)) + expandVertically(tween(180)) else EnterTransition.None,
                    exit = if (LocalMotionEnabled.current) fadeOut(tween(150)) + shrinkVertically(tween(150)) else ExitTransition.None
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(ShapeControl)
                            .background(appPalette.accentSurface)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        AppIcon(NavIcon.Speaker, appPalette.accent, Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            T("Read aloud", 16, FontWeight.Bold, appPalette.accent)
                            Spacer(Modifier.height(2.dp))
                            T(
                                speech.feedback,
                                14,
                                color = appPalette.text
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(interactionSource = null, indication = null, role = Role.Button) {
                        s.readerControlsExpanded = true
                    }
                    .semantics { contentDescription = "Open reader controls" },
                verticalAlignment = Alignment.CenterVertically
            ) {
                T("Open reader controls", 17, FontWeight.Bold, appPalette.text, Modifier.weight(1f))
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(appPalette.bg)
                        .border(1.dp, appPalette.outline, CircleShape),
                    contentAlignment = Alignment.Center
                ) { AppIcon(NavIcon.ChevronUp, appPalette.text, Modifier.size(20.dp)) }
            }
        }

        Spacer(Modifier.height(8.dp))
        val canPrev = current > 0
        val canNext = current < readerPages.lastIndex
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ReaderPageButton(
                label = "Previous",
                icon = NavIcon.ChevronLeft,
                enabled = canPrev,
                appPalette = appPalette,
                modifier = Modifier.weight(1f)
            ) {
                s.turnPage(maxOf(0, current - 1))
            }

            Column(Modifier.weight(1.25f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                T("${if (pdf) "Page" else "Chapter"} ${current + 1} of ${readerPages.size}", 14, FontWeight.SemiBold, appPalette.text, align = TextAlign.Center)
                Spacer(Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    (maxOf(0,current-2)..minOf(readerPages.lastIndex,current+2)).forEach { index ->
                        val active = index == s.page
                        Box(
                            Modifier
                                .width(if (active) 20.dp else 6.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(if (active) appPalette.accent else appPalette.outline)
                        )
                    }
                }
            }

            ReaderPageButton(
                label = "Next",
                icon = NavIcon.ChevronRight,
                enabled = canNext,
                appPalette = appPalette,
                modifier = Modifier.weight(1f)
            ) {
                s.turnPage(minOf(readerPages.lastIndex, current + 1))
            }
        }
        }
    }
}

@Composable
fun CollectionsScreen(s: S) = Page(
    s,
    "Collections",
    root = true,
    titleSize = 36,
    titleFamily = FontFamily.Serif,
    contentTopSpacing = 0.dp
) {
    val p = LocalPal.current
    val pendingBook = s.pendingCollectionBook
    T("Better books. Better together.", 26, FontWeight.Bold); Spacer(Modifier.height(6.dp))
    T("Gather your reading. Share the discovery.", 17, color = p.muted); Spacer(Modifier.height(20.dp))

    if (s.collectionFeedback != null) {
        Note("Collection updated", s.collectionFeedback!!)
        Spacer(Modifier.height(12.dp))
    }
    if (pendingBook != null) {
        T("Add ${pendingBook.title} to a collection", 20, FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        T("Choose a shelf, or create a new one.", 16, color = p.muted)
        CompactAction("Cancel adding book") { s.pendingCollectionBook = null }
        Spacer(Modifier.height(12.dp))
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(
            Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 64.dp)
                .shadow(3.dp, CircleShape).clip(CircleShape).background(p.accent)
                .clickable(role = Role.Button) {
                    s.colName = ""
                    s.colDescription = ""
                    s.showCollectionNameError = false
                    s.collectionFeedback = null
                    s.go(Route.NewCol)
                }
                .semantics { contentDescription = "Create a collection" }
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            T("+", 26, FontWeight.Normal, p.accentContent)
            Spacer(Modifier.width(12.dp))
            T("Create collection", 19, FontWeight.SemiBold, p.accentContent)
        }
    }
    Spacer(Modifier.height(20.dp))

    if (s.collections.isEmpty()) {
        Card {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(64.dp).clip(CircleShape).background(p.accentSurface),
                    contentAlignment = Alignment.Center
                ) { AppIcon(NavIcon.Collections, p.accent, Modifier.size(30.dp)) }
                Spacer(Modifier.height(16.dp))
                T("No collections yet", 24, FontWeight.Bold, mod = Modifier.fillMaxWidth(), align = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                T(
                    if (pendingBook == null) "Group books by mood, class, or friend. Your first shelf takes a few seconds."
                    else "Create a collection to add this book to your shelves.",
                    16,
                    color = p.muted,
                    mod = Modifier.fillMaxWidth(),
                    align = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }

    s.collections.forEach { collection ->
        val openEditCollection: () -> Unit = {
            s.activeCollectionId = collection.id
            s.pendingCollectionCreationId = null
            s.showDeleteCollectionConfirmation = false
            s.go(Route.EditCol)
        }
        Card(
            Modifier.padding(bottom = 14.dp),
            onClick = openEditCollection
        ) {
            val leadBook = collection.books.firstOrNull()
            val bookCount = collection.books.size
            val bookCountLabel = "$bookCount ${if (bookCount == 1) "book" else "books"}"

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                if (leadBook != null) {
                    Cover(
                        leadBook,
                        Modifier
                            .width(66.dp)
                            .height(90.dp)
                            .shadow(2.dp, RoundedCornerShape(12.dp)),
                        10
                    )
                } else {
                    Box(
                        Modifier
                            .width(66.dp)
                            .height(90.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.accentSurface)
                            .border(1.dp, p.outline, RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcon(NavIcon.Collections, p.accent, Modifier.size(26.dp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    T(collection.name, 23, FontWeight.Bold, p.text, family = FontFamily.Serif)
                    Spacer(Modifier.height(2.dp))
                    T(
                        collection.description.ifBlank { "Add a description" },
                        15,
                        color = p.muted
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(p.accentSurface)
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    ) {
                        T(bookCountLabel, 13, FontWeight.SemiBold, p.accent)
                    }
                }
            }

            if (pendingBook != null) {
                Spacer(Modifier.height(12.dp))
                val alreadyAdded = collection.books.any { s.sameEdition(it, pendingBook) }
                Btn(
                    if (alreadyAdded) "Already in this collection" else "Add book here",
                    primary = true,
                    enabled = !alreadyAdded,
                    onClick = {
                        if (collection.books.none { s.sameEdition(it, pendingBook) }) {
                            collection.books.add(pendingBook)
                            s.collectionFeedback = "${pendingBook.title} added to ${collection.name}."
                        }
                        s.pendingCollectionBook = null
                    }
                )
            }

            Spacer(Modifier.height(12.dp))
            val manageInteraction = remember { MutableInteractionSource() }
            val managePressed by manageInteraction.collectIsPressedAsState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clip(CircleShape)
                    .background(if (managePressed) p.accentSurface else p.card)
                    .border(1.dp, p.outline, CircleShape)
                    .clickable(
                        interactionSource = manageInteraction,
                        indication = null,
                        role = Role.Button,
                        onClick = openEditCollection
                    )
                    .semantics { contentDescription = "Manage books and share ${collection.name}" }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppIcon(NavIcon.Share, p.text, Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                T("Manage books & share", 16, FontWeight.SemiBold, p.text)
            }
        }
    }

    Foot("Only legal sources. Always credited.")
}

@Composable
fun NewColScreen(s: S) = Page(s, "New collection") {
    val p = LocalPal.current
    T("Make room for a good idea.", 28, FontWeight.Bold); Spacer(Modifier.height(10.dp))
    T("Create a collection for class, a friend, or you.", 17, color = p.muted); Spacer(Modifier.height(20.dp))
    var nameFocused by remember { mutableStateOf(false) }
    var descriptionFocused by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().shadow(2.dp, ShapeCard).clip(ShapeCard).background(p.card)
            .then(if (nameFocused) Modifier.border(2.dp, p.accent, ShapeCard) else Modifier)
            .padding(18.dp)
    ) {
        T("NAME YOUR COLLECTION", 12, FontWeight.Bold, p.muted)
        BasicTextField(
            value = s.colName,
            onValueChange = { s.colName = it.take(80); s.showCollectionNameError = false },
            singleLine = true,
            textStyle = TextStyle(fontSize = 24.sp, color = p.text),
            cursorBrush = SolidColor(p.accent),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                .onFocusChanged { nameFocused = it.isFocused }
                .semantics { contentDescription = "Collection name" },
            decorationBox = { inner -> Box { inner(); if (s.colName.isBlank()) T("e.g., Horror", 20, color = p.muted) } }
        )
    }
    AnimatedVisibility(
        visible = s.showCollectionNameError,
        enter = if (LocalMotionEnabled.current) fadeIn(tween(180)) + expandVertically(tween(180)) else EnterTransition.None,
        exit = if (LocalMotionEnabled.current) fadeOut(tween(150)) + shrinkVertically(tween(150)) else ExitTransition.None
    ) { T(s.collectionNameError, 14, color = p.error) }
    Spacer(Modifier.height(12.dp))
    Column(
        Modifier.fillMaxWidth().shadow(2.dp, ShapeCard).clip(ShapeCard).background(p.card)
            .then(if (descriptionFocused) Modifier.border(2.dp, p.accent, ShapeCard) else Modifier)
            .padding(18.dp)
    ) {
        T("DESCRIPTION", 12, FontWeight.Bold, p.muted)
        BasicTextField(
            value = s.colDescription,
            onValueChange = { s.colDescription = it.take(1000) },
            textStyle = TextStyle(fontSize = 18.sp, color = p.text),
            cursorBrush = SolidColor(p.accent),
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(top = 8.dp)
                .onFocusChanged { descriptionFocused = it.isFocused }
                .semantics { contentDescription = "Collection description" },
            decorationBox = { inner -> Box { inner(); if (s.colDescription.isBlank()) T("e.g., Books for weekend reading", 16, color = p.muted) } }
        )
    }
    Spacer(Modifier.height(16.dp))
    Note(
        "A small shelf, a shared adventure.",
        if (s.pendingCollectionBook == null) "Choose any name you like. You can search and add downloaded or catalog books after creating the collection."
        else "${s.pendingCollectionBook!!.title} will be added to this new collection."
    )
    Spacer(Modifier.height(20.dp))
    val createCollection: () -> Unit = {
        val name = s.colName.trim()
        val description = s.colDescription.trim()
        when {
            name.isBlank() -> {
                s.collectionNameError = "Enter a collection name to continue."
                s.showCollectionNameError = true
            }
            s.collections.any { it.name.equals(name, ignoreCase = true) } -> {
                s.collectionNameError = "A collection with that name already exists."
                s.showCollectionNameError = true
            }
            else -> {
                val initialBooks = mutableStateListOf<Book>()
                s.pendingCollectionBook?.let { initialBooks.add(it) }
                val collection = ShelfCollection(s.nextCollectionId++, name, description, initialBooks)
                s.collections.add(collection)
                s.activeCollectionId = collection.id
                s.pendingCollectionCreationId = collection.id
                s.pendingCollectionBook = null
                s.colName = ""
                s.colDescription = ""
                s.showCollectionNameError = false
                s.collectionFeedback = null
                s.back()
                s.go(Route.EditCol)
            }
        }
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.widthIn(max = 320.dp).fillMaxWidth().heightIn(min = 56.dp)
                .shadow(2.dp, CircleShape).clip(CircleShape).background(p.accent)
                .clickable(role = Role.Button, onClick = createCollection)
                .semantics { contentDescription = "Create collection" }
                .padding(horizontal = 20.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) { T("Create collection", 17, FontWeight.SemiBold, p.accentContent, align = TextAlign.Center) }
    }
}

@Composable
fun EditColScreen(s: S) {
    val p = LocalPal.current
    val collection = s.activeCollection
    if (collection == null) {
        Page(s, "Edit collection") {
            Note("No collection selected", "Choose or create a collection before editing books.")
            Btn("Back to collections") { s.goTab(Route.Collections) }
        }
        return
    }
    var lookupAttempt by remember(collection.id) { mutableIntStateOf(0) }
    var resolvingMembers by remember(collection.id) { mutableStateOf(false) }
    LaunchedEffect(collection.id, lookupAttempt) {
        val pending = collection.books.filter { s.offer(it).format.isBlank() }.map(s::collectionKey)
        resolvingMembers = pending.isNotEmpty()
        try {
            for ((source, id) in pending) {
                try {
                    val known = s.known.map(s::offer).filter { it.source == source && it.editionId == id }
                    val local = localOffers.filter { it.source == source && it.editionId == id }
                    val offers = known.ifEmpty { local }.ifEmpty { s.data.backend.resolve(BookReference(source, id)) }
                    s.register(offers)
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { /* Keep the reference for the next attempt. */ }
            }
        } finally { resolvingMembers = false }
    }
    var editName by remember(collection.id) { mutableStateOf(collection.name) }
    Column(Modifier.fillMaxSize().background(p.bg).padding(horizontal = SpacingPage)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            ActionIconButton(NavIcon.Back, "Navigate back", p.text, onClick = { s.back() }, outlinedCircle = true)
            Spacer(Modifier.width(12.dp))
            Text(collection.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = p.text,
                modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            T("${collection.books.size} ${if (collection.books.size == 1) "book" else "books"}", 15, color = p.muted, mod = Modifier.weight(1f))
            CompactAction("+ Add books", description = "Add books to collection") { s.go(Route.AddColBooks) }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item(key = "collection-details") {
                Column {
                    T("Collection name", 16, FontWeight.Bold)
                    BasicTextField(value = editName, onValueChange = { editName = it.take(80) },
                        textStyle = TextStyle(fontSize = 24.sp, color = p.text),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Collection name" })
                    if (editName.trim() != collection.name) {
                        val valid = editName.isNotBlank() && s.collections.none { it.id != collection.id && it.name.equals(editName.trim(),true) }
                        if (!valid) Foot("Enter a unique collection name.")
                        Btn("Save name", enabled = valid) { collection.name = editName.trim(); editName = collection.name }
                    }
                    Spacer(Modifier.height(8.dp))
                    T("Choose books to include in your collection.", 17, color = p.muted); Spacer(Modifier.height(12.dp))
                    Card {
                        T("DESCRIPTION", 12, FontWeight.Bold, p.muted)
                        BasicTextField(
                            value = collection.description,
                            onValueChange = { collection.description = it.take(1000) },
                            textStyle = TextStyle(fontSize = 18.sp, color = p.text),
                            cursorBrush = SolidColor(p.text),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(top = 8.dp)
                                .semantics { contentDescription = "Collection description" },
                            decorationBox = { inner -> Box { inner(); if (collection.description.isBlank()) T("Add a description (optional)", 16, color = p.muted) } }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (collection.books.any { s.offer(it).format.isBlank() }) item(key = "collection-pending") {
                Foot(if (resolvingMembers) "Looking up saved book references…" else "Some book details are unavailable. Your entire collection is still saved.")
                if (!resolvingMembers) Btn("Retry book details") { lookupAttempt++ }
            }
            if (collection.books.isEmpty()) item(key = "collection-empty") {
                Foot("No books in this collection yet. Tap Add books to get started.")
            }
            items(collection.books, key = { "member-${s.offer(it).key}" }) { book ->
                val current = s.known.firstOrNull { s.offer(it).key == s.offer(book).key } ?: book
                val downloaded = s.data.records.any { it.key == s.offer(book).key && it.status == "ready" }
                    || s.downloadedBooks.any { s.offer(it).key == s.offer(book).key }
                if (downloaded) {
                    LibraryPreview(s, current, removeLabel = "Remove from collection") {
                        collection.books.remove(book)
                    }
                } else {
                    // Catalog-only members remain supported. Do not pretend a file is saved locally.
                    SearchBookCard(current.title, current.author, "${current.fmt} · ${current.source}",
                        cover = { Cover(current, Modifier.width(68.dp).height(100.dp), 11) },
                        onDetails = { s.sel = current; s.page = 0; s.go(Route.Details) }) {
                        T("Not downloaded", 13, color = p.muted)
                        CompactAction("Book details") { s.sel = current; s.page = 0; s.go(Route.Details) }
                        CompactAction("Remove from collection") { collection.books.remove(book) }
                    }
                }
            }
            item(key = "collection-actions") {
                Column {
                    Btn("Download collection books", enabled = collection.books.isNotEmpty() && s.collectionDownloads.activeId == null) {
                        val refs = collection.books.map { s.offer(it).let { b -> BookReference(b.source, b.editionId) } }
                        s.collectionDownloads.start(s, collection, refs)
                    }
                    CollectionDownloadReport(s, collection.id)
                    Btn(
                        "Share collection",
                        tint = p.accent,
                        backgroundColor = p.card,
                        pressedColor = p.accentSurface,
                        textColor = p.accent,
                        outlineColor = p.accent,
                        contentAlignment = Alignment.Center,
                        contentPadding = 12.dp,
                        textSize = 15,
                        trailingIcon = NavIcon.Share
                    ) { s.go(Route.Share) }
                    if (s.pendingCollectionCreationId != collection.id) {
                        Spacer(Modifier.height(16.dp))
                        if (s.showDeleteCollectionConfirmation) {
                        Note(
                            "Delete collection?",
                            "This will remove ${collection.name} and its book list from this phone."
                        )
                        Spacer(Modifier.height(8.dp))
                        Btn(
                            "Delete collection",
                            tint = Color.White,
                            backgroundColor = p.error,
                            pressedColor = p.error.copy(red = p.error.red * 0.8f, green = p.error.green * 0.8f, blue = p.error.blue * 0.8f),
                            textColor = Color.White,
                            pressedTextColor = Color.White,
                            contentAlignment = Alignment.Center
                        ) {
                            s.collections.removeAll { it.id == collection.id }
                            s.activeCollectionId = null
                            s.showDeleteCollectionConfirmation = false
                            s.collectionFeedback = "${collection.name} was deleted."
                            s.goTab(Route.Collections)
                        }
                        Spacer(Modifier.height(8.dp))
                        Btn("Cancel deletion", contentAlignment = Alignment.Center) {
                            s.showDeleteCollectionConfirmation = false
                        }
                    } else {
                        Btn(
                            "Delete collection",
                            tint = p.error,
                            backgroundColor = p.card,
                            pressedColor = p.error.copy(alpha = 0.12f),
                            textColor = p.error,
                            outlineColor = p.error,
                            contentAlignment = Alignment.Center
                        ) { s.showDeleteCollectionConfirmation = true }
                        }
                    }
                    Foot("Source attribution is shown with each title.")
                }
            }
        }
        Btn("Done", primary = true, contentAlignment = Alignment.Center,
            mod = Modifier.padding(vertical = 8.dp)) { s.goTab(Route.Collections) }
    }
}

@Composable
fun AddCollectionBooksScreen(s: S) {
    val p = LocalPal.current
    val collection = s.activeCollection
    if (collection == null) {
        Page(s, "Add books to collection") {
            Note("No collection selected", "Choose or create a collection first.")
            Btn("Back to collections") { s.goTab(Route.Collections) }
        }
        return
    }
    var query by remember(collection.id) { mutableStateOf("") }
    var showCatalog by remember(collection.id) { mutableStateOf(false) }
    var selected by remember(collection.id) { mutableStateOf(emptySet<Pair<String, String>>()) }
    val present = collection.books.map(s::collectionKey).toSet()
    val downloaded = s.downloadedBooks.toList()
    val savedKeys = downloaded.map(s::collectionKey).toSet()
    // Preserve the old catalog-only collection workflow, but use downloaded books by default.
    val catalog = s.known.filterNot { s.collectionKey(it) in savedKeys }
    val candidates = downloaded + catalog
    val additions = collectionAdditions(collection.books, candidates, selected, s::collectionKey)
    val matches = collectionMatches(if (showCatalog) catalog else downloaded, query,
        s::collectionKey, { it.title }, { it.author })
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    LaunchedEffect(query, showCatalog) { listState.scrollToItem(0) }
    Column(Modifier.fillMaxSize().background(p.bg).padding(horizontal = SpacingPage)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionIconButton(NavIcon.Back, "Navigate back", p.text, onClick = { s.back() }, outlinedCircle = true)
            Text("Add books to collection", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = p.text,
                modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(collection.name, color = p.muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(ShapeControl).background(p.card)
            .border(1.dp, p.outline, ShapeControl).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon(NavIcon.Search, p.accent, Modifier.size(22.dp))
            BasicTextField(value = query, onValueChange = { query = it.take(160) }, singleLine = true,
                textStyle = TextStyle(fontSize = 16.sp, color = p.text), cursorBrush = SolidColor(p.accent),
                modifier = Modifier.weight(1f).testTag("collection-book-search")
                    .semantics { contentDescription = "Search collection books" },
                decorationBox = { inner -> Box {
                    if (query.isEmpty()) Text(if (showCatalog) "Search catalog books..." else "Search downloaded books...",
                        fontSize = 15.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                } })
            if (query.isNotEmpty()) androidx.compose.material3.IconButton(onClick = { query = "" },
                modifier = Modifier.size(48.dp).semantics { contentDescription = "Clear collection search" }) {
                Text("×", fontSize = 24.sp, color = p.accent)
            } else Spacer(Modifier.width(4.dp))
        }
        Spacer(Modifier.height(8.dp))
        SearchFilterRow("Books", listOf("Downloaded", "Catalog"), if (showCatalog) "Catalog" else "Downloaded") {
            showCatalog = it == "Catalog"
        }
        Spacer(Modifier.height(8.dp))
        T("${additions.size} selected", 14, FontWeight.SemiBold, p.accent)
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = listState,
            contentPadding = PaddingValues(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (matches.isEmpty()) item(key = "empty-picker") {
                Foot(if (query.isNotBlank()) "No matching books. Try another title or author."
                    else if (showCatalog) "No additional catalog books. Search the main catalog to discover more."
                    else "No downloaded books yet. Download a book or switch to Catalog.")
            }
            items(matches, key = { "catalog-${s.offer(it).key}" }) { book ->
                val id = s.collectionKey(book)
                val alreadyAdded = id in present
                val checked = alreadyAdded || id in selected
                SearchBookCard(book.title, book.author,
                    "${book.fmt} · ${if (showCatalog) book.source else "Downloaded"}",
                    cover = { Cover(book, Modifier.width(68.dp).height(100.dp), 11) },
                    onDetails = { if (!alreadyAdded) selected = toggleCollectionSelection(selected, id) },
                    modifier = Modifier.testTag("collection-picker-${s.offer(book).key}").semantics {
                        stateDescription = if (alreadyAdded) "Already in collection" else if (checked) "Selected" else "Not selected"
                    }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (alreadyAdded) "Already in collection" else if (checked) "Selected" else "Select book",
                            color = if (alreadyAdded) p.muted else p.accent, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        androidx.compose.material3.Checkbox(checked = checked,
                            enabled = !alreadyAdded, onCheckedChange = { value ->
                                if (!alreadyAdded) selected = if (value) selected + id else selected - id
                            }, modifier = Modifier.size(48.dp).semantics { contentDescription = "Select ${book.title}" })
                    }
                }
            }
        }
        Btn("Add selected books (${additions.size})", primary = true, enabled = additions.isNotEmpty(),
            contentAlignment = Alignment.Center, mod = Modifier.padding(vertical = 8.dp)) {
            // Re-check membership at commit, and never copy or delete a book file.
            val newBooks = collectionAdditions(collection.books, candidates, selected, s::collectionKey)
            collection.books.addAll(newBooks)
            s.back()
        }
    }
}

@Composable
fun ShareScreen(s: S) = Page(s, "Share collection") {
    val p = LocalPal.current
    val collection = s.activeCollection
    if (collection == null) {
        Note("No collection selected", "Create or choose a collection before sharing it.")
        Btn("Back to collections") { s.goTab(Route.Collections) }
        return@Page
    }
    T("Pass on a good read.", 28, FontWeight.Bold); Spacer(Modifier.height(10.dp))
    T(collection.name, 20, FontWeight.SemiBold, p.accent); Spacer(Modifier.height(12.dp))
    Card {
        T("IN THIS COLLECTION", 12, FontWeight.Bold, p.muted); Spacer(Modifier.height(8.dp))
        collection.books.forEach { T(it.title, 18, mod = Modifier.padding(vertical = 5.dp)) }
    }
    Spacer(Modifier.height(16.dp))
    val context = LocalContext.current
    var shareError by remember { mutableStateOf("") }
    if (shareError.isNotBlank()) Foot(shareError)
    Card(onClick = {
        runCatching {
            val refs = collection.books.map { val b = s.offer(it); BookReference(b.source,b.editionId) }
            require(refs.size in 1..30) { "Select between one and 30 books to share a link." }
            val link = CollectionLinks.encode(CollectionPreview(collection.name,refs))
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT,link),"Share reading list"))
        }.onFailure { shareError = it.message ?: "Sharing unavailable." }
    }) {
        Row {
            AppIcon(NavIcon.Share, p.accent, Modifier.size(30.dp)); Spacer(Modifier.width(24.dp))
            Column {
                T("Share Link", 22, FontWeight.Bold)
                T("Send a reading list. Friends download from the original, legal sources.", 15, color = p.muted)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Card(onClick = { s.go(Route.Nearby) }) {
        Row {
            AppIcon(NavIcon.Nearby, p.accent, Modifier.size(30.dp)); Spacer(Modifier.width(24.dp))
            Column {
                T("Nearby Sharing", 22, FontWeight.Bold)
                T("Send the entire reading list or eligible downloaded files to another phone.", 15, color = p.muted)
            }
        }
    }
    Foot("Links open in OpenShelf on the receiving phone.")
}

@Composable
fun SettingsScreen(s: S) = Page(
    s,
    "Settings",
    titleSize = 28,
    titleFamily = FontFamily.Serif,
    circleBackButton = true
) {
    val p = LocalPal.current
    val motionEnabled = LocalMotionEnabled.current

    @Composable
    fun SwitchPill(title: String, on: Boolean, set: (Boolean) -> Unit) {
        val thumbOffset by animateDpAsState(
            targetValue = if (on) 22.dp else 0.dp,
            animationSpec = if (motionEnabled) tween(160) else snap(),
            label = "switch thumb"
        )
        val trackColor = if (on) p.accent else p.muted.copy(alpha = 0.28f)
        Box(
            Modifier
                .width(56.dp)
                .height(34.dp)
                .clip(CircleShape)
                .background(trackColor)
                .toggleable(
                    value = on,
                    interactionSource = null,
                    indication = null,
                    role = Role.Switch,
                    onValueChange = set
                )
                .semantics {
                    contentDescription = title
                    stateDescription = if (on) "On" else "Off"
                }
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                Modifier
                    .offset(x = thumbOffset)
                    .size(28.dp)
                    .shadow(1.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }

    @Composable
    fun ToggleRow(title: String, sub: String, on: Boolean, set: (Boolean) -> Unit) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                T(title, 19, FontWeight.Bold)
                Spacer(Modifier.height(2.dp))
                T(sub, 14, color = p.muted)
            }
            SwitchPill(title, on, set)
        }
    }

    Card {
        T("Reading", 22, FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        T("EPUB text size · ${s.size} sp", 17)
        androidx.compose.material3.Slider(value = s.size.toFloat(), onValueChange = { s.size = it.toInt() }, valueRange = 12f..30f, steps = 17)
        Spacer(Modifier.height(8.dp))
        T("Read-aloud speed", 17)
        Spacer(Modifier.height(8.dp))
        Chips(listOf("0.75×","1×","1.25×"), when (s.speechRate) { 0.75f -> "0.75×"; 1.25f -> "1.25×"; else -> "1×" }) { s.speechRate = it.removeSuffix("×").toFloat() }
        Spacer(Modifier.height(16.dp))
        T("EPUB line spacing", 17)
        Spacer(Modifier.height(8.dp))
        Chips(listOf("Standard", "Wider"), if (s.lineSpacing > 1.3f) "Wider" else "Standard") { s.lineSpacing = if (it == "Wider") 1.7f else 1.3f }
    }
    Spacer(Modifier.height(16.dp))
    Card {
        T("Appearance", 22, FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Chips(listOf("System","Light","Sepia","Dark"), s.theme) { s.theme = it }
        T("The app and reader always use the same theme.", 14, color = LocalPal.current.muted)
        Spacer(Modifier.height(16.dp))
        ToggleRow("High contrast","Stronger text and surfaces",s.contrast) { s.contrast = it }
        Spacer(Modifier.height(12.dp))
        Btn("Android accessibility settings") { s.data.context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    Spacer(Modifier.height(16.dp))
    Card {
        T("Downloads and access", 22, FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        ToggleRow("Wi-Fi-only downloads","Save mobile data",s.wifi) { s.wifi = it }
        val storage = remember(s.data.records) { s.data.backend.storageSpace() }
        Spacer(Modifier.height(12.dp))
        T("Book storage", 16, FontWeight.SemiBold)
        T("Downloaded: ${formatStorageBytes(s.data.records.filter { it.status == "ready" }.sumOf { it.receivedBytes })}", 14)
        T("Available download storage: ${storage?.let { formatStorageBytes(it) } ?: "Unavailable"}", 14, color = LocalPal.current.muted)
        Spacer(Modifier.height(16.dp))
        val activity = generateSequence(LocalContext.current) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<MainActivity>().firstOrNull()
        if (activity != null) Btn(if (activity.lockEnabled) "Disable library lock" else "Lock library with device credential") { activity.authenticate(true) }
        Spacer(Modifier.height(12.dp))
        Btn("Receive nearby books") { s.activeCollectionId = null; s.go(Route.Nearby) }
    }

}

