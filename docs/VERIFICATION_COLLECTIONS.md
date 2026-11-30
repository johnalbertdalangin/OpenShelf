# Collection refinement — 1.9.3-catalog.5

Base: `OpenShelf_Final.zip` (1.9.3-catalog.4). Version code 24, unchanged application ID and database schema.

## Implemented
- The three-dot menu of downloaded cards in My Library (and the Home library section) includes Add to collection. It opens the existing collection chooser; users can add the same edition to multiple collections by repeating the action, or create a new collection with the book preselected. Duplicate membership is disabled and checked again at commit. The chooser has a cancel action and resets pending selections when leaving the tab.
- Downloaded members inside a collection reuse `LibraryPreview`, including its compact layout, local cover/short excerpt, and large-PDF manual-preview safeguard. Tapping opens the reader. Its remove action is labelled Remove from collection and changes membership only, never deleting the book. Catalog-only members retain access to their details and are explicitly marked Not downloaded.
- The collection header has a persistent Add books action. Its dedicated picker defaults to downloaded books and uses the existing `SearchBookCard` component (cover, title, author, format/source label, and selection control). Case-insensitive local title/author filtering works without network access. Selections survive query and Downloaded/Catalog tab changes. The Catalog tab preserves the original ability to add previously discovered catalog entries. It does not initiate new online searches. Existing members are checked/disabled. The bottom button adds all selected candidates, with duplicate protection matching the existing Room primary key (source + edition; one format per edition in each collection).
- Stored collection membership is restored even for legacy saved books with missing catalog metadata. Unresolved entries retain their references, display a neutral placeholder and remain ineligible for downloading/sharing until verified by existing policy. No rights approvals are created by this change.

## Executed host checks
- 20 Kotlin collection selection assertions (search, empty/no matches, multiple selections across queries, duplicate edition protection, distinct providers, missing selection).
- 12 existing search ordering and 14 search visibility assertions.
- 10 SQLite/database and bundled Gutenberg index tests, including new multiple-collection membership/removal isolation.
- 129 Java checks (Archive access 24, catalog policy 11, EPUB 8, Gutenberg links 16, rights 57, catalog matching 5, transfer framing 8).
- Large EPUB streaming fixture passed with a 24 MiB Java heap.
- Kotlin syntax parsing for modified/new UI and instrumentation files passed. Source comparison confirms backend, schema, resources, logo and icons unchanged.

## Android verification pending
The host has Kotlin and Java but no Android SDK/Gradle dependencies; the source ZIP is not an APK and no device tests were executed. New `CollectionLayoutTest` tests cover Library menu, selection across searches, duplicate exclusion and shared preview/removal. Existing catalog scroll test now targets the new picker. Build/install using `Setup-Windows.ps1 -Run`; use `-Test` on an unlocked test device. Check the picker at narrow width and large font with keyboard shown, selecting multiple titles, switching queries, existing members, adding to a second collection, restarting to confirm saved membership, removing a member without removing its local file, and opening a downloaded member offline. Test light/dark appearance and existing search/downloading/sharing as regressions. Real server availability and source rights restrictions are unchanged.
