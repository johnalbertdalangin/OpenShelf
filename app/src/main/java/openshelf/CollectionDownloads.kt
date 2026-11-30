package openshelf

import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ph.edu.openshelf.data.*

/** Uses the existing authorized downloader, not the Nearby file redistribution path. */
internal class CollectionDownloads {
    var activeId by mutableStateOf<Int?>(null)
        private set
    val reports = mutableStateMapOf<Int, CollectionQueueSummary>()

    fun start(s: S, collection: ShelfCollection, references: List<BookReference>) {
        if (activeId != null) return
        val refs = references.distinct()
        if (refs.isEmpty()) return
        val wifiOnly = s.wifi
        activeId = collection.id
        reports[collection.id] = CollectionQueueSummary(refs.size)
        s.scope.launch {
            var summary = CollectionQueueSummary(refs.size)
            try {
                for (ref in refs) {
                    fun matches(offer: BookOffer) = offer.source == ref.source && offer.editionId == ref.editionId
                    val member = collection.books.firstOrNull { matches(s.offer(it)) }
                    val title = member?.title ?: "${ref.source}/${ref.editionId}"
                    try {
                        val existing = s.data.backend.refreshDownloads().filter {
                            it.key.substringBeforeLast(':') == "${ref.source}:${ref.editionId}" &&
                                it.status in setOf("ready", "queued", "waiting", "downloading")
                        }.sortedBy { if (it.status == "ready") 0 else 1 }.firstOrNull()
                        if (existing != null) {
                            val book = s.known.firstOrNull { s.offer(it).key == existing.key } ?: existing.savedBook()
                            updateMember(s, collection, ref, book)
                            summary = summary.record(existing.status == "ready", true)
                        } else {
                            val local = (s.known.map(s::offer) + localOffers).filter(::matches)
                            // Always resolve the exact edition; a cached unavailable result must not mask a fresh offer.
                            val fresh = try { s.data.backend.resolve(ref) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { emptyList() }
                            s.register(fresh)
                            val candidates = collectionDownloadCandidates(
                                (fresh + local.filter { cached -> fresh.none { it.key == cached.key } }).filter(::matches),
                                { it.canDownload }, { it.format }, { it.key })
                            var accepted: DownloadRecord? = null
                            var chosen: BookOffer? = null
                            var reason = "No eligible download found. Check internet or source availability."
                            for (offer in candidates) {
                                try {
                                    // enqueue performs fresh source/rights checks and deduplicates under its lock.
                                    val record = s.data.backend.enqueue(offer, wifiOnly)
                                    if (record.status == "failed") { reason = record.error ?: "Download failed."; continue }
                                    accepted = record; chosen = offer; break
                                } catch (e: CancellationException) { throw e }
                                catch (e: Exception) { reason = e.message ?: "Could not start download." }
                            }
                            if (accepted != null && chosen != null) {
                                // Fresh metadata may have been stored by enqueue (e.g. a changed Archive URL).
                                val chosenKey = chosen.key
                                val current = try { s.data.backend.knownBooks().firstOrNull { it.key == chosenKey } ?: chosen }
                                catch (e: CancellationException) { throw e }
                                catch (_: Exception) { chosen }
                                s.register(listOf(current))
                                updateMember(s, collection, ref, current.displayBook())
                                summary = summary.record(accepted.status == "ready", true)
                            } else summary = summary.record(false, false, "$title: $reason")
                        }
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) { summary = summary.record(false, false, "$title: ${e.message ?: "Could not start download."}") }
                    reports[collection.id] = summary
                }
                try { s.data.refresh() } catch (e: CancellationException) { throw e } catch (_: Exception) { /* existing polling retries */ }
            } finally { activeId = null }
        }
    }

    private fun updateMember(s: S, collection: ShelfCollection, ref: BookReference, book: Book) {
        val index = collection.books.indexOfFirst { s.offer(it).let { o -> o.source == ref.source && o.editionId == ref.editionId } }
        if (index >= 0) collection.books[index] = book
    }
}

@Composable
internal fun CollectionDownloadReport(s: S, id: Int) {
    val report = s.collectionDownloads.reports[id] ?: return
    Foot(if (s.collectionDownloads.activeId == id) "Preparing downloads: ${report.processed}/${report.total}…"
        else "${report.ready} already saved · ${report.queued} download requests accepted · ${report.problems.size} could not start.")
    if (report.queued > 0) {
        Foot("Books appear in My Library after the file finishes downloading and passes verification.")
        Btn("View downloads") { s.goTab(Route.Downloads) }
    }
    report.problems.forEach { Foot(it) }
}
