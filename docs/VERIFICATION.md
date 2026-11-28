# OpenShelf 1.3 verification

## Changes in this build

| Reported issue | Behavior in 1.3 |
|---|---|
| 1. Crowded voice search | A dedicated microphone button sits beside a flexible text field. The keyboard Search action dismisses the keyboard. An unavailable recognizer displays a message. |
| 2. Slow search | Local and previously known title matches can appear immediately. Online requests start after a 180 ms typing pause. Cached results and responding providers can appear before the slowest provider finishes. The scrolling list creates cards as they enter view. |
| 3. Placeholder books | Fresh installations start with an empty library, an empty download queue and an empty collection picker. A blank search shows no sample books. Subject shortcuts run actual catalog searches. |
| 4. Add catalog scrolling | The existing collection editor uses one scrolling list with stable book IDs. The Done button stays outside that list and remains reachable. |
| 5. Crowded Settings | Reading settings, appearance and downloads/access each have their own section. Options wrap and the entire page scrolls. |
| 6. Finished downloads filling the queue | Completed files appear in My library. Cancel and Dismiss recheck the job identity and completion status before removing anything. Deleting a downloaded copy from My library requires confirmation. |
| 7. EPUB text size | The reader renders EPUB chapters as reflowable HTML. Adjusting the text size updates WebView scaling in the current chapter. |
| 8. Missing EPUB and PDF images | EPUB chapters retain their markup and can load images directly from the book offline. PDFs render the original page, including images. Downloaded covers use the EPUB cover or the PDF first page when available. |
| 9. Slow page turns | PDF rendering and EPUB reads run off the UI thread. The reader retains recent content and prepares the next page or chapter. |
| 10. Search history interrupting | Suggestions appear only while the empty search field has focus. Typing immediately removes suggestions. |
| 11. Repeated read-aloud taps | Read aloud follows the current book across manual and automatic page turns. Starting a new page cancels stale speech. Stop, leaving the reader, a speech failure or reaching the end clears playback. Image-only pages can be skipped when a later page exists. |
| 12. Crowded app layout | Filter chips wrap, narrow screens use smaller page margins, reader controls scroll within a bounded panel, and the bottom navigation and book lists allow flexible widths. |

## Build and host checks

- Android SDK 34, JDK 17 and Gradle 8.7 built the application and Android test APKs.
- The APK declares version 1.3, package openshelf.app and minimum API 24.
- Java test programs passed 11 catalog-policy checks, 5 search-matching checks, 8 EPUB checks and 8 transfer-framing checks. The EPUB cases include spine order, an image-only chapter, resource bytes, an embedded cover, missing metadata and size limits.
- All 4 Python SQLite tests passed. They cover cascading relationships, SQL statements, search-cache eviction and preserving bookmarks during migration.
- Live host checks reached Internet Archive search and the Green Tea Press PDF. The Gutendex search endpoint returned HTTP 403 from this network. Catalog uptime, file availability and response time depend on the provider.
- A real Think Python EPUB from Internet Archive yielded 241 ordered spine entries. The complete Green Tea Press PDF contained 244 pages. Image-specific tests use illustrated fixtures so they can run independently of the providers.

## Repeat the checks

From the project folder on Windows with JDK 17 and Python 3 installed:

~~~powershell
$classes = Join-Path $env:TEMP ("openshelf-qa-" + [guid]::NewGuid())
New-Item -ItemType Directory -Path $classes | Out-Null
$sources = @(Get-ChildItem backend/src/main/java/ph/edu/openshelf/data/*.java,qa/*.java | ForEach-Object FullName)
javac -d $classes $sources
java -cp $classes CatalogPolicyTest
java -cp $classes SearchTermsTest
java -cp $classes EpubSpineTest
java -cp $classes TransferFrameTest
python qa/test_database.py
python qa/check_catalogs.py
powershell -ExecutionPolicy Bypass -File .\Setup-Windows.ps1 -Test
~~~

Use a dedicated, unlocked Android test installation for the Android suite. The tests create temporary books and database entries. The included GitHub Actions workflow can also build and test the project.

## Android emulator results

An Android 8.1 emulator installed and launched the app. Six of seven tests passed on the first emulator run, including scrolling through 70 catalog entries with Done visible at 320 dp and 150% text, preserving a completed library file, rendering PDF pages, changing EPUB zoom and opening the next chapter. The home-to-search test failed at the keyboard Search action on an earlier installed APK. The packaged APK includes the explicit keyboard action. The final emulator rerun was interrupted, so its result is unconfirmed. Voice recognition, audible continuous playback, LDPlayer-specific behavior and page-turn latency on a physical phone remain unverified.
