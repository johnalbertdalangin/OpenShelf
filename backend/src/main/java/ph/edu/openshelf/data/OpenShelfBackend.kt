package ph.edu.openshelf.data

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.room.Room
import java.io.File
import java.util.UUID
import java.util.zip.ZipFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class SearchResult(
    val books: List<BookOffer>,
    val failedSources: List<String>,
    val cachedAt: Long? = null
)

class OpenShelfBackend(
    context: Context,
    private val catalogs: List<Catalog>,
    private val approvedHosts: Set<String>
) {
    private val app = context.applicationContext
    private val database = Room.databaseBuilder(app, LibraryDatabase::class.java, "openshelf.db")
        .addMigrations(object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE collection_items ADD COLUMN format TEXT")
                db.execSQL("ALTER TABLE collections ADD COLUMN description TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE TABLE IF NOT EXISTS offers (`key` TEXT NOT NULL PRIMARY KEY, payload TEXT NOT NULL)")
                db.execSQL("DELETE FROM bookmarks WHERE id NOT IN (SELECT MIN(id) FROM bookmarks GROUP BY bookKey,locator)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_bookmarks_bookKey_locator ON bookmarks(bookKey,locator)")
            }
        }).build()
    val library: LibraryDao = database.library()
    private val manager = checkNotNull(app.getSystemService(DownloadManager::class.java))
    private val lock = Mutex()

    suspend fun rememberBooks(books: List<BookOffer>) {
        library.storeOffers(books.filter(::eligible).map { StoredOffer(it.key, encode(listOf(it))) })
    }
    suspend fun knownBooks() = library.offers().flatMap { decode(it.payload) }

    suspend fun resolve(reference: BookReference): List<BookOffer> {
        val catalog = catalogs.firstOrNull { it.name == reference.source }
        val books = when (catalog) {
            is ArchiveCatalog -> catalog.resolve(reference.editionId)
            is GutendexCatalog -> catalog.resolve(reference.editionId)
            else -> emptyList()
        }.filter(::eligible)
        rememberBooks(books)
        return books
    }

    private fun matchesSource(file: File, book: BookOffer): Boolean {
        val expected = book.sourceSha1 ?: return true
        val digest = java.security.MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }.equals(expected,true)
    }

    suspend fun receive(book: BookOffer, staged: File) = withContext(Dispatchers.IO) {
        lock.withLock {
            require(book.redistributable && eligible(book) && supportedFile(staged, book.format) && matchesSource(staged,book))
            val previous = library.download(book.key)?.let { reconcile(it) }
            if (previous?.status == "ready") return@withLock
            check(previous == null || previous.status == "failed") { "This book already has a download." }
            val dest = File(app.filesDir, "${UUID.randomUUID()}.${book.format}")
            check(staged.renameTo(dest))
            try {
                library.saveDownload(DownloadRecord(book.key, -1L, book.title, book.format,
                    dest.absolutePath, "ready", dest.length(), dest.length()))
            } catch (e: Exception) { dest.delete(); throw e }
        }
    }

    suspend fun search(query: String, mode: SearchMode, onBooks: (List<BookOffer>) -> Unit = {}): SearchResult = coroutineScope {
        val term = query.trim()
        require(term.length in 1..150) { "Enter a search between 1 and 150 characters." }
        val cacheKey = "${mode.name}:${term.lowercase()}"
        val cached = library.cachedSearch(cacheKey)
        val previous = cached?.let { decode(it.payload) }.orEmpty()
        if (previous.isNotEmpty()) onBooks(previous)
        val responses = catalogs.map { source ->
            async {
                try {
                    val found = source.search(term, mode).filter(::eligible)
                    rememberBooks(found)
                    onBooks(found)
                    source.name to found
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    source.name to null
                }
            }
        }.awaitAll()
        val failures = responses.filter { it.second == null }.map { it.first }
        val books = responses.flatMap { it.second.orEmpty() }.distinctBy(BookOffer::key)
        val result = if (failures.isEmpty()) books else (books + previous).distinctBy(BookOffer::key)
        if (failures.isEmpty() || books.isNotEmpty()) {
            library.cache(CachedSearch(cacheKey, encode(result), System.currentTimeMillis()))
            library.pruneSearches()
        }
        val reused = failures.isNotEmpty() && previous.any { old -> books.none { it.key == old.key } }
        SearchResult(result, failures, if (reused) cached?.savedAt else null)
    }

    suspend fun enqueue(book: BookOffer, wifiOnly: Boolean, retry: Boolean = false): DownloadRecord = withContext(Dispatchers.IO) {
        lock.withLock {
            require(eligible(book)) { "This file is outside the configured catalog policy." }
            val savedOffer = library.offer(book.key)?.let { decode(it.payload).singleOrNull() }
            require(savedOffer != null && savedOffer.rights == book.rights && (savedOffer.url == book.url || (book.source == "gutendex" && book.editionId.matches(Regex("[0-9]+")) && book.url == "https://www.gutenberg.org/cache/epub/${book.editionId}/pg${book.editionId}-images-3.epub"))) { "Refresh this catalog entry before downloading." }
            val existing = library.download(book.key)?.let { reconcile(it) }
            if (existing != null && existing.status != "failed" &&
                !(retry && existing.status in setOf("queued", "waiting"))) return@withLock existing
            val directory = checkNotNull(app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS))
            val filename = "${UUID.randomUUID()}.${book.format}"
            require(book.sizeBytes == null || directory.usableSpace >= book.sizeBytes) { "Insufficient space." }
            val request = DownloadManager.Request(Uri.parse(book.url))
                .setTitle(book.title)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(app, Environment.DIRECTORY_DOWNLOADS, filename)
            if (wifiOnly) {
                @Suppress("DEPRECATION")
                request.setAllowedNetworkTypes(DownloadManager.Request.NETWORK_WIFI)
            }
            val id = manager.enqueue(request)
            val record = DownloadRecord(book.key, id, book.title, book.format,
                File(directory, filename).absolutePath, "queued")
            try {
                library.saveDownload(record)
            } catch (error: Exception) {
                manager.remove(id)
                throw error
            }
            if (existing != null) {
                if (existing.systemId >= 0) manager.remove(existing.systemId)
                File(existing.path).delete()
            }
            record
        }
    }

    suspend fun refreshDownloads(): List<DownloadRecord> = withContext(Dispatchers.IO) {
        lock.withLock { library.downloads().map { reconcile(it) } }
    }

    suspend fun removeDownload(key: String, queueJobId: Long? = null): Unit = withContext(Dispatchers.IO) {
        lock.withLock {
            val record = library.download(key) ?: return@withLock
            if (queueJobId != null && (record.systemId != queueJobId || reconcile(record).status == "ready")) return@withLock
            if (record.systemId >= 0) manager.remove(record.systemId)
            val file = File(record.path)
            check(!file.exists() || file.delete()) { "Could not remove the saved copy." }
            library.deleteDownload(key)
        }
    }

    private suspend fun reconcile(record: DownloadRecord): DownloadRecord {
        if (record.status == "ready" && File(record.path).let { it.isFile && it.length() > 0 && (record.totalBytes == null || it.length() == record.totalBytes) }) return record
        if (record.systemId < 0) return record.copy(status = "failed", error = "Saved file is missing.").also { library.saveDownload(it) }
        val updated = manager.query(DownloadManager.Query().setFilterById(record.systemId))?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            fun number(name: String) = cursor.getLong(cursor.getColumnIndexOrThrow(name))
            val status = number(DownloadManager.COLUMN_STATUS).toInt()
            val file = File(record.path)
            val (state, error) = when (status) {
                DownloadManager.STATUS_PENDING -> "queued" to null
                DownloadManager.STATUS_RUNNING -> "downloading" to null
                DownloadManager.STATUS_PAUSED -> "waiting" to when (number(DownloadManager.COLUMN_REASON).toInt()) {
                    DownloadManager.PAUSED_QUEUED_FOR_WIFI ->
                        "Waiting for Wi-Fi. Turn off Wi-Fi-only downloads in Settings, then retry to use this connection."
                    DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "Waiting for an internet connection."
                    DownloadManager.PAUSED_WAITING_TO_RETRY -> "The book server could not send the file. Android will retry."
                    else -> "Download paused."
                }
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val offer = library.offer(record.key)?.let { decode(it.payload).firstOrNull() }
                    if (file.isFile && supportedFile(file, record.format) && (offer == null || matchesSource(file,offer))) {
                        "ready" to null
                    } else {
                        "failed" to "Missing or invalid book file."
                    }
                }
                else -> "failed" to when (val reason = number(DownloadManager.COLUMN_REASON).toInt()) {
                    403, 404, 410 -> "The source refused the request or removed this file (HTTP $reason). Try another edition."
                    in 500..599 -> "The book server is unavailable (HTTP $reason). Retry later."
                    DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough storage to download this book."
                    DownloadManager.ERROR_CANNOT_RESUME -> "The source could not resume this download. Tap Retry to start again."
                    else -> "Download failed (Android reason $reason)."
                }
            }
            record.copy(status = state, error = error,
                receivedBytes = number(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR),
                totalBytes = number(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).takeIf { it >= 0 })
        } ?: record.copy(status = "failed", error = "Download no longer exists.")
        if (updated != record) library.saveDownload(updated)
        return updated
    }

    private fun eligible(book: BookOffer): Boolean =
        book.format in setOf("epub", "pdf") && book.rights.isNotBlank() &&
            catalogs.any { it.name == book.source } && isTrustedUrl(book.url, approvedHosts)

    private fun supportedFile(file: File, format: String): Boolean = runCatching {
        if (format == "pdf") {
            file.inputStream().use { input ->
                "%PDF-".all { input.read() == it.code }
            }
        } else {
            ZipFile(file).use { zip ->
                val mime = zip.getEntry("mimetype") ?: return@use false
                zip.getInputStream(mime).use { input ->
                    "application/epub+zip".all { input.read() == it.code } && input.read() == -1
                } &&
                    zip.getEntry("META-INF/container.xml") != null
            }
        }
    }.getOrDefault(false)

    private fun encode(books: List<BookOffer>): String = JSONArray().apply {
        books.forEach { book ->
            put(JSONObject().put("source", book.source).put("id", book.editionId)
                .put("title", book.title).put("author", book.author).put("format", book.format)
                .put("url", book.url).put("rights", book.rights)
                .put("size", book.sizeBytes ?: JSONObject.NULL).put("share", book.redistributable).put("sha1",book.sourceSha1))
        }
    }.toString()

    private fun decode(payload: String): List<BookOffer> = JSONArray(payload).let { rows ->
        List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            BookOffer(row.getString("source"), row.getString("id"), row.getString("title"),
                row.getString("author"), row.getString("format"), row.getString("url"), row.getString("rights"),
                if (row.isNull("size")) null else row.getLong("size"), row.getBoolean("share"), row.optString("sha1").takeIf { it.length == 40 })
        }.filter(::eligible)
    }
}
