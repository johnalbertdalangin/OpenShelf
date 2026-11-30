package ph.edu.openshelf.data

/** Reviewed, finite publisher catalog; no scraping or private feed credentials. */
object SelectedCatalogs {
    val openStax = ReviewedCatalog("openstax", listOf(
        pdf("college-algebra-2e", "College Algebra 2e", "Jay Abramson", "College-Algebra-2e-WEB.pdf", "mathematics algebra education"),
        pdf("introductory-statistics-2e", "Introductory Statistics 2e", "Barbara Illowsky, Susan Dean", "Introductory_Statistics_2e_-_WEB.pdf", "mathematics statistics probability education"),
        pdf("university-physics-volume-1", "University Physics Volume 1", "Samuel J. Ling, Jeff Sanny, William Moebs", "UniversityPhysicsVol1-WEB.pdf", "physics mechanics engineering science education"),
        pdf("principles-economics-3e", "Principles of Economics 3e", "Steven A. Greenlaw, David Shapiro, Daniel MacDonald", "principles-economics-3e_-_WEB.pdf", "economics business social science education"),
        pdf("psychology-2e", "Psychology 2e", "Rose M. Spielman, William J. Jenkins, Marilyn D. Lovett", "Psychology2e_WEB.pdf", "psychology social science education"),
        pdf("calculus-volume-1", "Calculus Volume 1", "Gilbert Strang, Edwin Herman", "calculus-volume-1_-_WEB.pdf", "calculus mathematics engineering education")
    ))
    private fun pdf(id: String, title: String, author: String, file: String, subjects: String): ReviewedCatalog.Entry {
        val url = "https://assets.openstax.org/oscms-prodcms/media/documents/$file"
        val license = CatalogPolicy.openStaxLicense(id, "pdf", url)
        check(license.isNotBlank())
        return ReviewedCatalog.Entry(BookOffer("openstax", id, title, author, "pdf", url, license,
            rightsEvidence = "openstax-reviewed-v1"), listOf(subjects))
    }
    // Individual public listings only. US status is not enough for Philippine file rights.
    val standardEbooks = ReviewedCatalog("standardebooks", listOf(
        listing("jane-austen/pride-and-prejudice", "Pride and Prejudice", "Jane Austen", "classics romance fiction"),
        listing("bram-stoker/dracula", "Dracula", "Bram Stoker", "classics fantasy horror fiction"),
        listing("john-william-polidori/the-vampire", "The Vampire", "John William Polidori", "classics fantasy horror fiction")
    ))
    private fun listing(id: String, title: String, author: String, subjects: String) = ReviewedCatalog.Entry(
        BookOffer("standardebooks", id, title, author, "epub", "", "Rights not verified in PH · https://standardebooks.org/ebooks/$id"), listOf(subjects))
    val status = "OpenStax: reviewed local catalog (6 PDFs). Standard Ebooks: 3 reviewed listings; full feed requires authorized access. Feedbooks: original service discontinued; no verified active catalog."
}
