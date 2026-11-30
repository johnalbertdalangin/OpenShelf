package openshelf

fun main() {
    data class Entry(val id: String, val title: String, val resolved: Boolean)
    val referenceOf: (Entry) -> String = { it.id }
    val placeholder: (String) -> Entry = { Entry(it, it, false) }
    val refs = listOf("archive:a", "gutendex:b", "openstax:c", "standardebooks:d", "archive:a")
    val online = listOf(Entry("archive:a", "Book A", true), Entry("openstax:c", "Book C", true))
    val partial = readingListMembers(refs, online, referenceOf, placeholder)
    check(partial.size == 4)
    check(partial.map(referenceOf) == refs.distinct())
    check(partial[0].title == "Book A")
    check(!partial[1].resolved)
    check(partial[2].resolved)
    check(!partial[3].resolved)
    val offline = readingListMembers(refs, emptyList(), referenceOf, placeholder)
    check(offline.size == 4)
    check(offline.none { it.resolved })
    check(missingReadingListMembers(online, offline, referenceOf).map(referenceOf) == listOf("gutendex:b", "standardebooks:d"))
    check(missingReadingListMembers(partial, partial, referenceOf).isEmpty())
    println("Shared collection import checks: 10 passed")
}
