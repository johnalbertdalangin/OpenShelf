package openshelf

import java.util.Locale

/** Collection membership is unique by source + edition (the Room primary key), not by file format. */
internal fun <T, K> collectionMatches(books: List<T>, query: String, key: (T) -> K,
    title: (T) -> String, author: (T) -> String): List<T> {
    val terms = query.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }
    val matches = books.distinctBy(key).filter { book ->
        val text = "${title(book)} ${author(book)}".lowercase(Locale.ROOT)
        terms.all { text.contains(it) }
    }
    return rankSearchResults(matches, query, { 0 }, title, author)
}

internal fun <T, K> collectionAdditions(existing: List<T>, candidates: List<T>, selected: Set<K>,
    key: (T) -> K): List<T> {
    val present = existing.map(key).toHashSet()
    return candidates.filter { key(it) in selected && present.add(key(it)) }
}

internal fun <K> toggleCollectionSelection(selected: Set<K>, key: K): Set<K> =
    if (key in selected) selected - key else selected + key
