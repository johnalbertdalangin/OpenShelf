package openshelf

/** A reading-list import must keep every unique reference, even when lookup is offline. */
internal fun <R, B> readingListMembers(
    references: List<R>,
    resolved: List<B>,
    referenceOf: (B) -> R,
    placeholder: (R) -> B
): List<B> = references.distinct().map { ref ->
    resolved.firstOrNull { referenceOf(it) == ref } ?: placeholder(ref)
}

/** Add only missing references; existing members and local files are left untouched. */
internal fun <R, B> missingReadingListMembers(existing: List<B>, incoming: List<B>, referenceOf: (B) -> R): List<B> {
    val present = existing.map(referenceOf).toMutableSet()
    return incoming.filter { present.add(referenceOf(it)) }
}
