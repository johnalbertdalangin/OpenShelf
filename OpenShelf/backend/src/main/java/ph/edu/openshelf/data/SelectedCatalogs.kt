package ph.edu.openshelf.data

/** Reviewed, finite publisher catalog; no scraping or private feed credentials. */
object SelectedCatalogs {
    val openStax = ReviewedCatalog("openstax", listOf(
        pdf("college-algebra-2e", "College Algebra 2e", "Jay Abramson", "College-Algebra-2e-WEB.pdf", "mathematics algebra education"),
        pdf("introductory-statistics-2e", "Introductory Statistics 2e", "Barbara Illowsky, Susan Dean", "Introductory_Statistics_2e_-_WEB.pdf", "mathematics statistics probability education"),
        pdf("university-physics-volume-1", "University Physics Volume 1", "Samuel J. Ling, Jeff Sanny, William Moebs", "UniversityPhysicsVol1-WEB.pdf", "physics mechanics engineering science education"),
        pdf("principles-economics-3e", "Principles of Economics 3e", "Steven A. Greenlaw, David Shapiro, Daniel MacDonald", "principles-economics-3e_-_WEB.pdf", "economics business social science education"),
        pdf("psychology-2e", "Psychology 2e", "Rose M. Spielman, William J. Jenkins, Marilyn D. Lovett", "Psychology2e_WEB.pdf", "psychology social science education"),
        pdf("calculus-volume-1", "Calculus Volume 1", "Gilbert Strang, Edwin Herman", "calculus-volume-1_-_WEB.pdf", "calculus mathematics engineering education"),
        pdf("biology-2e", "Biology 2e", "Mary Ann Clark, Matthew Douglas, Jung Choi", "Biology2e-WEB_ICOFkGu.pdf", "biology science education life science"),
        pdf("chemistry-2e", "Chemistry 2e", "Paul Flowers, Klaus Theopold, Richard Langley, William R. Robinson", "Chemistry2e-WEB.pdf", "chemistry science engineering education"),
        pdf("college-physics-2e", "College Physics 2e", "Paul Peter Urone, Roger Hinrichs", "College_Physics_2e-WEB_7Zesafu.pdf", "physics mechanics science engineering education"),
        pdf("introduction-sociology-3e", "Introduction to Sociology 3e", "OpenStax", "introduction-sociology-3e_-_WEB.pdf", "sociology social science education history")
    ))
    private fun pdf(id: String, title: String, author: String, file: String, subjects: String): ReviewedCatalog.Entry {
        val url = "https://assets.openstax.org/oscms-prodcms/media/documents/$file"
        val license = CatalogPolicy.openStaxLicense(id, "pdf", url)
        check(license.isNotBlank())
        return ReviewedCatalog.Entry(BookOffer("openstax", id, title, author, "pdf", url, license,
            rightsEvidence = "openstax-reviewed-v1"), listOf(subjects))
    }
    // Individual listings only; do not access restricted bulk feeds.
    val standardEbooks = ReviewedCatalog("standardebooks", listOf(
        listing("jane-austen/pride-and-prejudice", "Pride and Prejudice", "Jane Austen", "classics romance fiction"),
        listing("bram-stoker/dracula", "Dracula", "Bram Stoker", "classics fantasy horror fiction"),
        listing("john-william-polidori/the-vampire", "The Vampire", "John William Polidori", "classics fantasy horror fiction"),
        listing("jane-austen/emma", "Emma", "Jane Austen", "classics romance fiction"),
        listing("jane-austen/sense-and-sensibility", "Sense and Sensibility", "Jane Austen", "classics romance fiction"),
        listing("jane-austen/persuasion", "Persuasion", "Jane Austen", "classics romance fiction"),
        listing("jane-austen/northanger-abbey", "Northanger Abbey", "Jane Austen", "classics romance fiction mystery"),
        listing("jane-austen/mansfield-park", "Mansfield Park", "Jane Austen", "classics romance fiction")
    ))
    private fun listing(id: String, title: String, author: String, subjects: String): ReviewedCatalog.Entry {
        val url = CatalogPolicy.standardEbookUrl(id)
        val offer = if (url.isNotEmpty()) BookOffer("standardebooks", id, title, author, "epub", url,
            CatalogPolicy.CLASSIC_RIGHTS, rightsEvidence = "standardebooks-reviewed-classic-v1")
        else BookOffer("standardebooks", id, title, author, "epub", "", "Rights not verified in PH · https://standardebooks.org/ebooks/$id")
        return ReviewedCatalog.Entry(offer, listOf(subjects))
    }
    val status = "OpenStax: public publisher catalog with 10 offline PDF listings. Gutendex: live search, offline catalog and 6 reviewed classic editions. Standard Ebooks: 8 individual listings (2 download candidates); full feed requires authorization. Feedbooks: inactive; no verified active catalog."
}
