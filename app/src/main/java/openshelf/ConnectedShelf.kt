package openshelf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import ph.edu.openshelf.data.*
import java.io.File
import java.net.URI

private val ids = listOf("1342", "11", "84", "1661")
private const val license = "Project Gutenberg · Public domain in the US"
val featuredOffers by lazy {
    books.mapIndexed { index, book ->
        val id = ids[index]
        BookOffer("gutendex", id, book.title, book.author, "epub",
            "https://www.gutenberg.org/cache/epub/$id/pg$id-images-3.epub", license)
    }
}

private val localEntries = listOf(
    featuredOffers[0] to listOf("fiction", "romance", "classics"),
    featuredOffers[1] to listOf("fiction", "fantasy", "children", "classics"),
    featuredOffers[2] to listOf("fiction", "horror", "science fiction", "classics"),
    featuredOffers[3] to listOf("fiction", "mystery", "detective", "classics"),
    classic("345", "Dracula", "Bram Stoker") to listOf("fiction", "horror", "classics"),
    classic("98", "A Tale of Two Cities", "Charles Dickens") to listOf("fiction", "historical fiction", "classics")

)

private fun classic(id: String, title: String, author: String) =
    BookOffer("gutendex", id, title, author, "epub",
        "https://www.gutenberg.org/cache/epub/$id/pg$id-images-3.epub", license)

internal val localOffers = localEntries.map { it.first } + selectedPublisherOffers()
private fun selectedPublisherOffers() = listOf(SelectedCatalogs.openStax, SelectedCatalogs.standardEbooks).flatMap { it.allOffers() }
private val localCatalogs = localEntries.groupBy { (book, _) -> book.source }.map { (source, entries) ->
    ReviewedCatalog(source, entries.map { (book, categories) -> ReviewedCatalog.Entry(book, categories) })
} + listOf(SelectedCatalogs.openStax, SelectedCatalogs.standardEbooks)
internal fun localSearch(query: String, mode: SearchMode) =
    if (query.isBlank()) emptyList() else localCatalogs.flatMap { it.match(query, mode) }

fun BookOffer.displayBook() = Book(title, author, format.uppercase(), sizeBytes?.let {
    "%.1f MB".format(it / 1048576.0)
} ?: "Size unavailable", if (source == "greenteapress") "Green Tea Press" else if (source == "googlebooks") "Google Books" else if (source == "archive") "Internet Archive" else if (source == "openstax") "OpenStax" else if (source == "standardebooks") "Standard Ebooks" else if (source == "gutendex") "Gutendex" else source, books.firstOrNull { it.title == title }?.color ?: Mint,
    rights, offer = this)

class ConnectedShelf private constructor(val context: Context) {
    companion object {
        @Volatile private var shared: ConnectedShelf? = null
        fun get(context: Context): ConnectedShelf = shared ?: synchronized(this) {
            shared ?: ConnectedShelf(context.applicationContext).also { shared = it }
        }
    }
    private val archive = ArchiveCatalog()
    val backend = OpenShelfBackend(context, listOf(GutendexCatalog { id, format, url ->
        if (format == "epub" && URI(url).path.let {
                it.startsWith("/ebooks/$id.") || it.startsWith("/cache/epub/$id/")
            }) RightsApproval(license) else null
    }, archive, SelectedCatalogs.openStax, SelectedCatalogs.standardEbooks),
        setOf("www.gutenberg.org", "gutenberg.org", "archive.org", "assets.openstax.org"))
    internal val history = SearchHistory(context)
    var records by mutableStateOf(emptyList<DownloadRecord>())
    var error by mutableStateOf("")
    suspend fun refresh() { records = backend.refreshDownloads() }
}

fun pdfPage(file: File, page: Int, targetWidth: Int = 1080): Bitmap = withPdf(file) { pdf ->
    pdf.openPage(page).use {
        val scale = minOf(targetWidth.toFloat() / it.width, 2400f / it.height, kotlin.math.sqrt(1_800_000.0 / (it.width.toDouble() * it.height)).toFloat())
        val width = (it.width * scale).toInt().coerceAtLeast(1)
        val height = (it.height * scale).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(android.graphics.Color.WHITE)
            it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } catch (e: Throwable) { bitmap.recycle(); throw e }
    }
}

fun <T> withPdf(file: File, action: (PdfRenderer) -> T): T =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use(action)
    }


// Opening a large PDF automatically can allocate native parser memory even for a thumbnail.
internal fun needsManualPreview(record: DownloadRecord): Boolean = record.format.equals("pdf", true) &&
    maxOf(record.receivedBytes, record.totalBytes ?: 0L) > 32L * 1024 * 1024

private val thumbnails = object : android.util.LruCache<String, Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}
private val missingThumbnails = android.util.LruCache<String, Boolean>(100)

internal fun bookThumbnail(record: DownloadRecord): Bitmap? {
    val cacheKey = record.path + ":" + record.receivedBytes
    thumbnails.get(cacheKey)?.let { return it }
    if (missingThumbnails.get(cacheKey) == true) return null
    val file = File(record.path)
    val result = try {
        if (record.format == "pdf") pdfPage(file, 0, 200)
        else {
            val path = EpubSpine.coverPath(file)
            if (path == null) null else {
                val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
                EpubSpine.openImage(file, path).use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
                options.inJustDecodeBounds = false
                while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 512) options.inSampleSize *= 2
                EpubSpine.openImage(file, path).use { android.graphics.BitmapFactory.decodeStream(it, null, options) }
            }
        }
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { thumbnails.evictAll(); return null }
    if (result != null) thumbnails.put(cacheKey, result) else missingThumbnails.put(cacheKey, true)
    return result
}
