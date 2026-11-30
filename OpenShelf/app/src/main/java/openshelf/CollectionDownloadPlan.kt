package openshelf

/** Prefer PDF over EPUB, but preserve the collection's exact source and edition. */
internal fun <T> collectionDownloadCandidates(
    offers: List<T>, eligible: (T) -> Boolean, format: (T) -> String, key: (T) -> String
): List<T> = offers.filter { eligible(it) && format(it) in setOf("pdf", "epub") }
    .distinctBy(key).sortedBy { if (format(it) == "pdf") 0 else 1 }

internal data class CollectionQueueSummary(
    val total: Int,
    val processed: Int = 0,
    val ready: Int = 0,
    val queued: Int = 0,
    val problems: List<String> = emptyList()
) {
    val complete: Boolean get() = processed == total
    fun record(alreadyReady: Boolean, accepted: Boolean, problem: String = ""): CollectionQueueSummary = copy(
        processed = processed + 1,
        ready = ready + if (alreadyReady) 1 else 0,
        queued = queued + if (!alreadyReady && accepted) 1 else 0,
        problems = if (accepted || alreadyReady) problems else problems + problem
    )
}
