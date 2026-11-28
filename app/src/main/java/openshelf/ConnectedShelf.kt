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
private val pythonBook = BookOffer("greenteapress", "thinkpython2", "Think Python, 2nd edition",
    "Allen B. Downey", "pdf", "https://greenteapress.com/thinkpython2/thinkpython2.pdf",
    "CC BY-NC 3.0 · Green Tea Press", redistributable = true)

val featuredOffers by lazy {
    books.mapIndexed { index, book ->
        val id = ids[index]
        BookOffer("gutendex", id, book.title, book.author, "epub",
            "https://www.gutenberg.org/cache/epub/$id/pg$id-images-3.epub", license)
    } + pythonBook
}

private val localEntries = listOf(
    featuredOffers[0] to listOf("fiction", "romance", "classics"),
    featuredOffers[1] to listOf("fiction", "fantasy", "children", "classics"),
    featuredOffers[2] to listOf("fiction", "horror", "science fiction", "classics"),
    featuredOffers[3] to listOf("fiction", "mystery", "detective", "classics"),
    classic("345", "Dracula", "Bram Stoker") to listOf("fiction", "horror", "classics"),
    classic("98", "A Tale of Two Cities", "Charles Dickens") to listOf("fiction", "historical fiction", "classics"),
    pythonBook to listOf("programming", "computer science", "education")
)

private fun classic(id: String, title: String, author: String) =
    BookOffer("gutendex", id, title, author, "epub",
        "https://www.gutenberg.org/cache/epub/$id/pg$id-images-3.epub", license)

internal val localOffers = localEntries.map { it.first }
private val localCatalogs = localEntries.groupBy { (book, _) -> book.source }.map { (source, entries) ->
    ReviewedCatalog(source, entries.map { (book, categories) -> ReviewedCatalog.Entry(book, categories) })
}
internal fun localSearch(query: String, mode: SearchMode) =
    if (query.isBlank()) emptyList() else localCatalogs.flatMap { it.match(query, mode) }

fun BookOffer.displayBook() = Book(title, author, format.uppercase(), sizeBytes?.let {
    "%.1f MB".format(it / 1048576.0)
} ?: "Size unavailable", if (source == "greenteapress") "Green Tea Press" else if (source == "archive") "Internet Archive" else "Project Gutenberg", books.firstOrNull { it.title == title }?.color ?: Mint,
    rights, offer = this)

class ConnectedShelf private constructor(val context: Context) {
    companion object {
        @Volatile private var shared: ConnectedShelf? = null
        fun get(context: Context): ConnectedShelf = shared ?: synchronized(this) {
            shared ?: ConnectedShelf(context.applicationContext).also { shared = it }
        }
    }
    val backend = OpenShelfBackend(context, listOf(GutendexCatalog { id, format, url ->
        if (format == "epub" && URI(url).path.let {
                it.startsWith("/ebooks/$id.") || it.startsWith("/cache/epub/$id/")
            }) RightsApproval(license) else null
    }, ArchiveCatalog()) + localCatalogs.filter { it.name == "greenteapress" },
        setOf("www.gutenberg.org", "gutenberg.org", "greenteapress.com", "archive.org"))
    var records by mutableStateOf(emptyList<DownloadRecord>())
    var error by mutableStateOf("")
    suspend fun refresh() { records = backend.refreshDownloads() }
}

fun pdfPage(file: File, page: Int, targetWidth: Int = 1080): Bitmap = withPdf(file) { pdf ->
    pdf.openPage(page).use {
        val scale = minOf(targetWidth.toFloat() / it.width, 3000f / it.height)
        val width = (it.width * scale).toInt().coerceAtLeast(1)
        val height = (it.height * scale).toInt().coerceAtLeast(1)
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
            bitmap.eraseColor(android.graphics.Color.WHITE)
            it.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        }
    }
}

fun <T> withPdf(file: File, action: (PdfRenderer) -> T): T =
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use(action)
    }


private val thumbnails = android.util.LruCache<String, Bitmap>(20)

internal fun bookThumbnail(record: DownloadRecord): Bitmap? {
    thumbnails.get(record.path)?.let { return it }
    val file = File(record.path)
    val result = try {
        if (record.format == "pdf") pdfPage(file, 0, 200)
        else {
            val bytes = EpubSpine.cover(file) ?: return null
            val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
            options.inJustDecodeBounds = false
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 512)
                options.inSampleSize = 2 * options.inSampleSize.coerceAtLeast(1)
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        }
    } catch (_: Exception) { null }
    if (result != null) thumbnails.put(record.path, result)
    return result
}
