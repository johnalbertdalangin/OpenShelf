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
    val cachedAt: Long? = null,
    val discoveries: List<BookDiscovery> = emptyList(),
    val archiveHasMore: Boolean = false
)

class OpenShelfBackend(
    context: Context,
    private val catalogs: List<Catalog>,
    private val approvedHosts: Set<String>
) {
    private val app = context.applicationContext
    private val gutenbergIndex = GutenbergIndex(app)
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
        library.storeOffers(books.filter(::catalogEntry).map { StoredOffer(it.key, encode(listOf(it))) })
    }
    suspend fun knownBooks() = library.offers().flatMap { decode(it.payload, includeLegacy = true) }

    suspend fun archivePage(query: String, mode: SearchMode, number: Int): Pair<List<BookOffer>, Boolean> {
        val result = catalogs.filterIsInstance<ArchiveCatalog>().single().page(query, mode, number)
        val approved = result.first.filter(::catalogEntry)
        rememberBooks(approved)
        return approved to result.second
    }

    suspend fun resolve(reference: BookReference): List<BookOffer> {
        val catalog = catalogs.firstOrNull { it.name == reference.source }
        val books = when (catalog) {
            is GoogleBooksCatalog -> catalog.resolve(reference.editionId)
            is ArchiveCatalog -> catalog.resolve(reference.editionId)
            is GutendexCatalog -> try {
                catalog.resolve(reference.editionId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                gutenbergIndex.resolve(reference.editionId).ifEmpty { throw e }
            }
            is OpenStaxCatalog -> catalog.resolve(reference.editionId)
            is ReviewedCatalog -> catalog.edition(reference.editionId)
            else -> emptyList()
        }.filter(::catalogEntry)
        rememberBooks(books)
        return books
    }

    private suspend fun freshOffer(reference: BookReference, format: String): BookOffer? {
        val catalog = catalogs.firstOrNull { it.name == reference.source }
        val candidates = when (catalog) {
            is GoogleBooksCatalog -> catalog.resolve(reference.editionId)
            is ArchiveCatalog -> catalog.resolve(reference.editionId)
            is GutendexCatalog -> try {
                catalog.resolve(reference.editionId)
            } catch (e: CancellationException) { throw e }
            catch (e: java.io.IOException) {
                if (e is CatalogHttpError && e.status !in 500..599 && e.status != 429) throw e
                gutenbergIndex.resolve(reference.editionId)
            }
            is OpenStaxCatalog -> catalog.resolve(reference.editionId)
            is ReviewedCatalog -> catalog.edition(reference.editionId)
            else -> emptyList()
        }
        val candidate = candidates.firstOrNull { it.source == reference.source && it.editionId == reference.editionId && it.format == format }
        if (candidate != null) rememberBooks(listOf(candidate))
        return candidate
    }

    // Only evidence independently obtained on this phone is eligible for offline reuse.
    // A failed or explicitly denied lookup must never become an approval from the peer.
    private val shareProofs = app.getSharedPreferences("nearby-source-proofs-v1", Context.MODE_PRIVATE)
    private val proofLifetime = 24L * 60 * 60 * 1000
    private fun proofKey(key: String, suffix: String) = "$key:$suffix"
    private fun proofFresh(key: String): Boolean {
        val age = System.currentTimeMillis() - shareProofs.getLong(proofKey(key, "time"), 0L)
        return age in 0..proofLifetime
    }
    private fun cachedShare(reference: BookReference, format: String): BookOffer? {
        val key = "${reference.source}:${reference.editionId}:$format"
        if (!proofFresh(key)) return null
        val raw = shareProofs.getString(proofKey(key, "offer"), null) ?: return null
        return runCatching { decode(raw).singleOrNull() }.getOrNull()
            ?.takeIf { it.key == key && it.canShare && eligible(it) }
    }
    private fun clearShareProof(key: String) {
        shareProofs.edit().remove(proofKey(key, "offer")).remove(proofKey(key, "time"))
            .remove(proofKey(key, "digest")).apply()
    }
    suspend fun resolveShare(reference: BookReference, format: String): BookOffer = withContext(Dispatchers.IO) {
        val key = "${reference.source}:${reference.editionId}:$format"
        val fresh = try { freshOffer(reference, format) }
        catch (e: CancellationException) { throw e }
        catch (e: java.io.IOException) {
            if (e is CatalogHttpError && e.status !in 500..599 && e.status != 429) { clearShareProof(key); throw e }
            return@withContext cachedShare(reference, format)
                ?: throw java.io.IOException("Connect to the internet to verify this edition on this phone.", e)
        }
        if (fresh == null || !fresh.canShare || !eligible(fresh)) {
            clearShareProof(key)
            error("Rights not verified for sharing this edition. Share its reading-list reference instead.")
        }
        // Archive has an independent source checksum. Publisher proofs are recorded only
        // after independently comparing the actual official file (below).
        if (fresh.source == "archive") {
            shareProofs.edit().putString(proofKey(key, "offer"), encode(listOf(fresh)))
                .putLong(proofKey(key, "time"), System.currentTimeMillis()).apply()
        }
        fresh
    }

    private fun sha256(input: java.io.InputStream, expectedLength: Long): ByteArray {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        var size = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            require(n.toLong() <= expectedLength - size) { "Source file size does not match." }
            size += n
            digest.update(buffer, 0, n)
        }
        require(size == expectedLength) { "Source file size does not match." }
        return digest.digest()
    }

    private fun matchesSharingSource(file: File, book: BookOffer): Boolean {
        if (!book.canShare || !supportedFile(file, book.format) || file.length() <= 0) return false
        if (book.source == "archive") return book.sourceSha1 != null && matchesSource(file, book)
        val key = book.key
        val local = file.inputStream().use { sha256(it, file.length()) }
        val hex = local.joinToString("") { "%02x".format(it) }
        // Reuse a recent digest only if independently acquired on this device and tied to
        // the exact URL, license and edition. Never trust the sender's frame digest for rights.
        val cached = cachedShare(BookReference(book.source, book.editionId), book.format)
        if (cached != null && cached.url == book.url && cached.rights == book.rights &&
            cached.rightsEvidence == book.rightsEvidence && shareProofs.getString(proofKey(key, "digest"), "") == hex) return true
        val connection = java.net.URL(book.url).openConnection() as javax.net.ssl.HttpsURLConnection
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        return try {
            val verified = connection.responseCode == 200 && connection.inputStream.use {
                java.security.MessageDigest.isEqual(local, sha256(it, file.length()))
            }
            if (verified) shareProofs.edit().putString(proofKey(key, "offer"), encode(listOf(book)))
                .putString(proofKey(key, "digest"), hex).putLong(proofKey(key, "time"), System.currentTimeMillis()).apply()
            verified
        } catch (e: java.io.IOException) {
            throw java.io.IOException("Connect to the internet to verify the original publisher file on this phone.", e)
        } finally { connection.disconnect() }
    }

    suspend fun verifySend(book: BookOffer, record: DownloadRecord): BookOffer = withContext(Dispatchers.IO) {
        require(record.key == book.key && record.status == "ready") { "Book not ready for sharing." }
        val stored = library.download(book.key)
        require(stored != null && stored == record) { "Saved book has changed. Refresh and retry." }
        val fresh = resolveShare(BookReference(book.source, book.editionId), book.format)
        require(fresh.url == book.url && matchesSharingSource(File(record.path), fresh)) { "File or redistribution rights could not be verified." }
        fresh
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

    suspend fun receive(reference: BookReference, format: String, staged: File): BookOffer = withContext(Dispatchers.IO) {
        // Resolve from this device's own provider evidence, never the sender's metadata.
        val fresh = resolveShare(reference, format)
        require(matchesSharingSource(staged, fresh)) { "Incoming file or redistribution rights could not be verified." }
        rememberBooks(listOf(fresh))
        lock.withLock {
            val previous = library.download(fresh.key)?.let { reconcile(it) }
            if (previous?.status == "ready") return@withLock
            check(previous == null || previous.status == "failed") { "This book already has a download." }
            val dest = File(app.filesDir, "${UUID.randomUUID()}.${fresh.format}")
            check(staged.renameTo(dest)) { "Could not save received file." }
            try {
                library.saveDownload(DownloadRecord(fresh.key, -1L, fresh.title, fresh.format,
                    dest.absolutePath, "ready", dest.length(), dest.length()))
            } catch (e: Exception) { dest.delete(); throw e }
        }
        fresh
    }

    private data class SourceResult(val books: List<BookOffer>, val discoveries: List<BookDiscovery> = emptyList(), val more: Boolean = false)
    private data class SourceCache(val result: SourceResult, val saved: Long)
    private val sourceGates = catalogs.associate { it.name to Mutex() }
    private val sourceCaches = catalogs.associate { it.name to object : LinkedHashMap<String, SourceCache>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SourceCache>?) = size > 30
    } }
    @Volatile private var googleRevision = 0
    fun googleCredentialsChanged() { googleRevision++ }

    suspend fun search(query: String, mode: SearchMode, force: Boolean = false, onDiscoveries: (List<BookDiscovery>) -> Unit = {}, onBooks: (List<BookOffer>) -> Unit = {}): SearchResult = coroutineScope {
        val term = query.trim()
        require(term.length in 1..150) { "Enter a search between 1 and 150 characters." }
        val cacheKey = "catalog6:${mode.name}:${term.lowercase(java.util.Locale.ROOT)}"
        val cached = library.cachedSearch(cacheKey)
        val previous = cached?.let { decode(it.payload) }.orEmpty()
        if (previous.isNotEmpty()) onBooks(previous)
        // Bundled matches do not depend on Gutendex or network latency.
        val indexed = if (catalogs.any { it is GutendexCatalog }) try {
            gutenbergIndex.search(term, mode).filter(::catalogEntry)
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { emptyList() } else emptyList()
        if (indexed.isNotEmpty()) { rememberBooks(indexed); onBooks(indexed) }
        val responses = catalogs.map { source ->
            async {
                var failure: String? = null
                val result = try {
                    sourceGates.getValue(source.name).withLock {
                        val key = if (source is GoogleBooksCatalog) "$cacheKey:$googleRevision" else cacheKey
                        val cache = sourceCaches.getValue(source.name)
                        val now = android.os.SystemClock.elapsedRealtime()
                        val hit = cache[key]
                        if (!force && hit != null && now - hit.saved < 300_000L) hit.result
                        else {
                            val fresh = when (source) {
                                is GoogleBooksCatalog -> source.searchAll(term, mode).let { SourceResult(it.offers, it.discoveries) }
                                is ArchiveCatalog -> source.page(term, mode, 1).let { SourceResult(it.first, more = it.second) }
                                else -> SourceResult(source.search(term, mode))
                            }
                            cache[key] = SourceCache(fresh, android.os.SystemClock.elapsedRealtime())
                            fresh
                        }
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    failure = catalogFailure(source.name, e)
                    if (source is GutendexCatalog && indexed.isNotEmpty()) failure += " · showing Gutendex offline catalog matches"
                    SourceResult(emptyList())
                }
                if (source is OpenStaxCatalog && source.usingFallback && failure == null)
                    failure = "OpenStax: live catalog unavailable · showing saved publisher listings"
                val found = result.books.filter(::catalogEntry)
                rememberBooks(found)
                onBooks(found)
                if (result.discoveries.isNotEmpty()) onDiscoveries(result.discoveries)
                failure to result.copy(books = found)
            }
        }.awaitAll()
        val failures = responses.mapNotNull { it.first }
        val books = (responses.flatMap { it.second.books } + indexed).distinctBy(BookOffer::key)
        val result = if (failures.isEmpty()) books else (books + previous).distinctBy(BookOffer::key)
        if (failures.isEmpty() || books.isNotEmpty()) {
            library.cache(CachedSearch(cacheKey, encode(result), System.currentTimeMillis()))
            library.pruneSearches()
        }
        val reused = failures.isNotEmpty() && previous.any { old -> books.none { it.key == old.key } }
        SearchResult(result, failures, if (reused) cached?.savedAt else null,
            responses.flatMap { it.second.discoveries }, responses.any { it.second.more })
    }

    fun storageSpace(): Long? = try {
        app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let { directory ->
            if (directory.isDirectory || directory.mkdirs()) directory.usableSpace else null
        }
    } catch (_: Exception) { null }

    suspend fun enqueue(book: BookOffer, wifiOnly: Boolean, retry: Boolean = false): DownloadRecord = withContext(Dispatchers.IO) {
        require(catalogEntry(book)) { "Invalid catalog entry." }
        val fresh = freshOffer(BookReference(book.source, book.editionId), book.format)
        require(fresh != null && eligible(fresh)) {
            if (book.source == "archive") "Source does not expose an accessible ${book.format.uppercase()} file. Download unavailable."
            else "Rights not verified. Download unavailable."
        }
        require(book.source == "archive" || fresh.url == book.url) { "The source file changed. Refresh this catalog entry before downloading." }
        lock.withLock {
            val book = fresh
            val savedOffer = library.offer(book.key)?.let { decode(it.payload).singleOrNull() }
            require(savedOffer != null && eligible(savedOffer) && savedOffer.url == book.url && savedOffer.rights == book.rights && savedOffer.sourceSha1 == book.sourceSha1) { "Refresh this catalog entry before downloading." }
            val existing = library.download(book.key)?.let { reconcile(it) }
            if (existing != null && existing.status != "failed" &&
                !(retry && existing.status in setOf("queued", "waiting"))) return@withLock existing
            val directory = checkNotNull(app.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)) { "Download storage is unavailable." }
            check(directory.isDirectory || directory.mkdirs()) { "Download storage is unavailable." }
            val filename = "${UUID.randomUUID()}.${book.format}"
            val reserve = 16L * 1024 * 1024
            val available = directory.usableSpace
            require(available >= reserve && (book.sizeBytes == null || book.sizeBytes <= available - reserve)) {
                "Not enough phone storage. Free some space and retry."
            }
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
        val saved = library.offer(record.key)?.let { decode(it.payload).firstOrNull() }
        if (saved == null || !eligible(saved)) {
            if (record.status == "failed") return record
            manager.remove(record.systemId)
            File(record.path).delete()
            return record.copy(status = "failed", error = "Rights not verified. Download unavailable.").also { library.saveDownload(it) }
        }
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
                    try {
                        val requestedUrl = cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_URI))
                        if (file.isFile && supportedFile(file, record.format) && (offer != null && eligible(offer) && requestedUrl == offer.url && matchesSource(file,offer))) {
                            "ready" to null
                        } else "failed" to "Missing or invalid book file."
                    } catch (_: OutOfMemoryError) {
                        "failed" to "Not enough memory to verify this book. Close other apps and retry."
                    } catch (e: Exception) {
                        "failed" to "Could not verify the downloaded book. Retry."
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

    private fun catalogEntry(book: BookOffer): Boolean =
        book.format in setOf("epub", "pdf") && book.editionId.isNotBlank() && book.title.isNotBlank() &&
            catalogs.any { it.name == book.source }

    private fun eligible(book: BookOffer): Boolean = catalogEntry(book) && book.canDownload &&
        isTrustedUrl(book.url, approvedHosts)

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
                .put("size", book.sizeBytes ?: JSONObject.NULL).put("share", book.redistributable).put("sha1",book.sourceSha1)
                .put("evidence",book.rightsEvidence).put("preview",book.previewAllowed))
        }
    }.toString()

    private fun decode(payload: String, includeLegacy: Boolean = false): List<BookOffer> = JSONArray(payload).let { rows ->
        List(rows.length()) { index ->
            val row = rows.getJSONObject(index)
            val reviewedLicense = if (row.getString("source") == "greenteapress")
                CatalogPolicy.publisherLicense(row.getString("id"), row.getString("format"), row.getString("url")) else ""
            BookOffer(row.getString("source"), row.getString("id"), row.getString("title"),
                row.getString("author"), row.getString("format"), row.getString("url"), reviewedLicense.ifBlank { row.getString("rights") },
                if (row.isNull("size")) null else row.getLong("size"), row.optBoolean("share"), row.optString("sha1").takeIf { it.length == 40 },
                row.optString("evidence"), row.optBoolean("preview"))
        }.filter { catalogEntry(it) || (includeLegacy && it.source in setOf("greenteapress", "googlebooks")) }
            .map { if (!CatalogPolicy.activeSource(it.source)) it.copy(url = "", rightsEvidence = "", previewAllowed = false, redistributable = false) else it }
    }
}
