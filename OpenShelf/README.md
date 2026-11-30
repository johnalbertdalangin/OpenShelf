# OpenShelf 1.9.3-catalog.6 — Catalog source recovery

Based on `OpenShelf_Collections_Clean.zip` (1.9.3-catalog.5). Package ID, existing database, colors, icon, reader and Android DownloadManager remain unchanged. No new APK is bundled.

## Active sources and restrictions

* Internet Archive: general live search without license or indexed-format clauses, 40 item IDs per page; actual public PDF/EPUB files from source metadata and approved URLs required. Collection membership alone does not block downloads; explicit access restrictions remain enforced. Public access is not a copyright determination. Missing license or checksum does not block ordinary access; sharing still requires a recognized redistribution license and independent source checksum.
* Gutendex: live search and offline Gutenberg index retained. Six reviewed classic edition IDs (1342, 345, 84, 1661, 98, 2701) can offer official EPUB downloads; other editions remain discovery-only until reviewed. The final download resolver now supports Gutendex. The classic rights review is limited to original-language older works; the source copyright warning still applies. Nearby Sharing remains disabled for these titles.
* OpenStax: live public publisher catalog with a 30-minute in-memory snapshot and 10 locally indexed fallback PDF listings. Explicit official PDF links permit personal downloads; only individually reviewed licensed editions remain eligible for sharing. No private API or scraping. PDFs are not bundled.
* Standard Ebooks: eight individual listings, two with reviewed download candidates (Pride and Prejudice and Emma); the remaining six are discovery-only. Uses the ordinary individual-file delivery URL, not a restricted catalog feed. Full OPDS feed requires authorized access.
* Feedbooks: requested but inactive. The original service closed in 2024; no authorized working replacement feed established. No dummy catalog or DOAB substitution.

Google Books, Open Library and Green Tea Press are removed from new searches. Google key configuration is removed. Previously downloaded files and stored metadata are retained; new downloads/sharing from retired sources are disabled. Pending retired-source downloads may be cancelled. Historical classes/docs for retired providers remain but are not registered as active sources.

Search and Browse by Subject display eligible PDFs and EPUBs immediately as they arrive, with unavailable listings hidden during loading and collapsed by default after completion. Use Show unavailable books to inspect those listings. Source metadata and URL do not guarantee a live server response. Gutendex is the display label; Project Gutenberg attribution is retained in rights details. See `docs/VERIFICATION_CATALOG6.md`.

## Collection refinement

Use the three-dot menu on a downloaded book in My Library or Home to add it to a collection. In a collection, tap Add books to search downloaded titles/authors and select multiple books; use Catalog for the previously known catalog entries. Downloaded collection members use the same previews as My Library, and removing one from the collection does not delete its file. Existing members cannot be added twice. See `docs/VERIFICATION_COLLECTIONS.md`.

## Run from VS Code on Windows

1. Extract the ZIP. In VS Code choose **File → Open Folder** and select the inner **OpenShelf** folder containing both `settings.gradle.kts` and `Setup-Windows.ps1`.
2. Install a full JDK 17 and the Android SDK for source builds. JDK 21 also works with this setup script. To install Microsoft JDK 17 from PowerShell, run `winget install --id Microsoft.OpenJDK.17 --exact`. If you already use Android Studio, open its SDK Manager and install **Android SDK Platform 34**, **Android SDK Build-Tools 34.0.0** and **Android SDK Platform-Tools**. Accept the SDK licenses. You can continue all project work in VS Code.
3. The script detects the SDK in the default Windows location. It selects JDK 17 or 21 from JAVA_HOME, common Windows installation folders, or Android Studio. It prints the selected Java version and uses that JDK for both the Gradle launcher and build process. For a custom installation set `ANDROID_HOME` to your Android SDK folder and `JAVA_HOME` to your JDK folder in Windows Environment Variables. Reopen VS Code after changing them. The included `.env.example` shows the setting names. A project .env file is optional documentation only. The script reads the Windows environment.
4. To run on a phone, enable Developer options and USB debugging, connect by USB, unlock the phone and accept the computer’s debugging authorization. Use one connected device running Android 7 or later. A running Android emulator can also be used for the single-device tests.
5. In **Terminal → New Terminal**, use PowerShell and run the command below. The first run needs internet access to download Gradle and the Android dependencies. The script checks the Gradle ZIP checksum, builds both modules, installs the debug APK and opens OpenShelf.

~~~powershell
powershell -ExecutionPolicy Bypass -File .\Setup-Windows.ps1 -Run
~~~

For the APK alone, omit `-Run`. Gradle writes it to `app/build/outputs/apk/debug/app-debug.apk`. For the included Android tests, run the following with one test device connected. Use an unlocked test device with OpenShelf's optional library lock turned off.

~~~powershell
powershell -ExecutionPolicy Bypass -File .\Setup-Windows.ps1 -Test
~~~

If the script reports a missing platform, verify that `ANDROID_HOME\platforms\android-34\android.jar` exists. If installation fails, run `& "$env:ANDROID_HOME\platform-tools\adb.exe" devices` in PowerShell. An authorized phone shows **device**. If Gradle dependency downloads fail, retry on a connection that permits Gradle, Google Maven and Maven Central.

## Device testing

Search College Algebra 2e or University Physics Volume 1; download and open the publisher PDF. Search Dracula or browse Classics; Gutendex reviewed editions should be listed. Try Emma for Standard Ebooks and Biology 2e for OpenStax. Try a licensed Internet Archive PDF/EPUB. Check previous books, bookmarks and progress. Verify Nearby Sharing on two phones using an independently verified licensed file. Do not uninstall an existing app with saved data; use the same signing key for an in-place upgrade.

Host checks are not Android integration tests. Android SDK and live network tests were unavailable in the editing environment. See docs/VERIFICATION_CATALOG6.md.
