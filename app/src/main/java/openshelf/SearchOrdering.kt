package openshelf

import java.util.Locale

/** A catalog link is an offer, not proof of a successful live download. */
internal fun searchGroup(format: String, hasDownload: Boolean): Int = when {
    !hasDownload -> 2
    format.equals("PDF", ignoreCase = true) -> 0
    format.equals("EPUB", ignoreCase = true) -> 1
    else -> 2
}

private fun searchWords(value: String): List<String> =
    Regex("[\\p{L}\\p{N}]+").findAll(value.lowercase(Locale.ROOT)).map { it.value }.toList()

/** Exact titles outrank partial title/author matches. Ties keep the catalog order. */
internal fun searchRelevance(query: String, title: String, author: String): Int {
    val terms = searchWords(query)
    if (terms.isEmpty()) return 0
    val titles = searchWords(title)
    val authors = searchWords(author)
    val phrase = terms.joinToString(" ")
    val titleText = titles.joinToString(" ")
    val authorText = authors.joinToString(" ")
    return when {
        titleText == phrase -> 600
        authorText == phrase -> 550
        titleText.startsWith(phrase) -> 500
        authorText.startsWith(phrase) -> 450
        titleText.contains(phrase) -> 400
        terms.all { term -> titles.any { it.startsWith(term) } } -> 350
        terms.all { term -> authors.any { it.startsWith(term) } } -> 300
        terms.all { term -> (titles + authors).any { it.startsWith(term) } } -> 250
        else -> terms.count { term -> (titles + authors).any { it.startsWith(term) } }.coerceAtMost(200)
    }
}

internal fun <T> rankSearchResults(items: List<T>, query: String,
    group: (T) -> Int, title: (T) -> String, author: (T) -> String,
    source: ((T) -> String)? = null): List<T> {
    val sorted = items.map { item -> Triple(item, group(item), searchRelevance(query, title(item), author(item))) }
        .sortedWith(compareBy<Triple<T, Int, Int>> { it.second }.thenByDescending { it.third })
    if (source == null) return sorted.map { it.first }
    // Only rotate equally relevant results within the same availability/format group.
    return sorted.groupBy { it.second to it.third }.values.flatMap { tier ->
        val queues = tier.groupBy { source(it.first) }.values.map { it.iterator() }
        buildList { while (queues.any { it.hasNext() }) for (queue in queues) if (queue.hasNext()) add(queue.next().first) }
    }
}

/** Keep unavailable matches out of the first results, including during incremental loading. */
internal data class SearchSections<T>(val available: List<T>, val unavailable: List<T>, val unavailableCount: Int)

internal fun <T> searchSections(items: List<T>, pending: Boolean, expanded: Boolean,
    isAvailable: (T) -> Boolean): SearchSections<T> {
    val (available, unavailable) = items.partition(isAvailable)
    return SearchSections(available, if (!pending && expanded) unavailable else emptyList(),
        if (pending) 0 else unavailable.size)
}
