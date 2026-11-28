# OpenShelf for Android

OpenShelf finds publicly offered EPUB and PDF books, downloads them to a phone and keeps each reader’s progress, bookmarks and collections on that device. The existing Kotlin and Jetpack Compose app calls the included backend module directly. Room initializes the database on first launch. The public catalogs require no API key.

## Install OpenShelf 1.3 in LDPlayer

1. Extract the release ZIP. Start an LDPlayer instance running Android 7.0 or later.
2. Drag **OpenShelf.apk** from the extracted folder onto the running emulator, or select it using LDPlayer’s **Install APK** button.
3. Open **OpenShelf**. On a fresh installation, My library and Downloads start empty. To try a PDF, open Search, enter **Think Python**, open the Green Tea Press edition and tap **Download free**. When it finishes, open it from **My library**.
4. If Android reports a signature conflict with your current installation, keep that installation and its library. If you built it on your PC, rebuild the included project on the same PC using the same Android signing key and the VS Code steps below. Android requires the matching key for an in-place update. Uninstalling clears app data.

The included APK is a signed debug build for direct installation. The app uses its local Room backend without a separate server or API keys. The APK supports x86, x86_64, ARMv7 and ARM64. Exact test coverage is in [VERIFICATION.md](docs/VERIFICATION.md) and the release inventory is in [CHANGES.md](docs/CHANGES.md).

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

## Try the main workflows

- **Search and download.** Set the format to **All** and the mode to **Title or author**. Type **Dracula**, **Dickens**, or **Think Python** to check the bundled catalog. Bundled matches appear while the app looks for more titles online. Search for *Pride and Prejudice* for a catalog EPUB or *Think Python* for the publisher PDF. Open its details to see the source and rights label. Select **Download free** and follow progress in Downloads. Wi-Fi-only downloads wait for Wi-Fi. If LDPlayer reports no eligible connection, turn off Settings → Wi-Fi-only downloads and tap Retry in Downloads. Retry starts a fresh request for failed, queued or paused downloads.
- **Read offline.** After a download finishes, open it in My library. Change page or chapter, add a bookmark, leave the reader, then reopen the same book. Installed offline Android speech data is required for offline read-aloud. Image-only PDFs have no text to speak.
- **Share a reading list.** Create a named collection, add titles and choose **Share collection → Share Link**. A link contains a title and source identifiers for up to 30 books. Both phones need OpenShelf to open the custom link. New Internet Archive editions need an online metadata lookup before saving.
- **Send a book nearby.** Use two phones with Google Play services, nearby permissions, Bluetooth and Wi-Fi enabled. The receiver opens Settings → Receive nearby books. The sender opens a collection → Share collection → Nearby Sharing. Compare the displayed codes before accepting. Keep both screens open until the receiver confirms the save. Start with a publisher-downloaded copy of *Think Python*. Transfers are limited to one eligible file at a time and 64 MiB per file. The receiver must already know the edition. Received copies cannot be forwarded through Nearby.
- **Access and settings.** The project uses one library per Android installation. There are no sample accounts, remote credentials or admin roles. The optional library lock in Settings uses the Android device credential. Theme, contrast, reader typography, speech speed and Wi-Fi preference are saved on this phone.

## Project layout

| Path | Purpose |
|---|---|
| app/ | Compose screens, navigation, speech, PDF rendering, sharing, credential prompt and device tests |
| backend/ | Catalog clients, catalog policy, Room database and migration, DownloadManager integration, EPUB and transfer processing |
| schema/openshelf.sql | Standalone SQLite initialization script matching the app tables and indexes. Room initializes and upgrades the actual device database automatically. |
| qa/ | Repeatable host regressions and read-only live catalog probes |
| docs/ | Original proposal, verification results and file inventory |

The Gradle files pin dependency versions. The ZIP includes the installable APK alongside the source. Gradle retrieves build dependencies when you rebuild. On macOS or Linux with Android SDK 34, JDK 17 and Gradle 8.7 installed, run `gradle :app:assembleDebug` from the project root.

## Search and reader behavior

Search shows matching known titles immediately and adds provider results as they arrive. The search field stays visible while results scroll. Previous searches appear only when you focus an empty search field. Tapping a subject on Home starts a category search.

Completed downloads automatically leave Downloads. Open them or explicitly delete their device copies in My library. Removing a book from a collection only changes collection membership.

Open reader controls to change EPUB size and font or start read-aloud. Read-aloud follows manual page turns and advances through readable pages until the end or until you stop it. Text size applies to reflowable EPUB text. PDF pages and text embedded in pictures keep their original layout. The Android speech engine and installed voices determine audio support. EPUB embedded illustrations and PDF pages work offline. Cover artwork comes from the downloaded book when possible, with a catalog image or title as fallback.

For an independent Android build, the project includes a manual GitHub Actions workflow. With the project files at the root of your own repository, select **Actions → Android verification → Run workflow**. It builds a debug APK and runs the connected test suite on an API 34 emulator. The workflow uploads the APK after a successful build and publishes available test reports. Nearby radio and device-credential behavior still require physical-device testing.
