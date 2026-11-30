<div align="center">
  <img src="app/src/main/res/drawable-nodpi/openshelf_logo.png" alt="OpenShelf logo" width="300" />

  # OpenShelf

  **Discover. Download. Read. Organize.**

  A native Android digital library for students and everyday readers.

  ![Android](https://img.shields.io/badge/Android-7.0%2B-146B57)
  ![Kotlin](https://img.shields.io/badge/Kotlin-2.0.20-146B57)
  ![Jetpack Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-146B57)
  ![Version](https://img.shields.io/badge/version-1.9.3--catalog.6-146B57)
</div>

## About the Project

OpenShelf is a mobile application designed to make digital reading more accessible and convenient. It brings together multiple book catalogs, PDF and EPUB downloads, offline reading, and personal library management in one place.

The project aims to help students and general readers discover reading materials without having to visit several different websites. Downloaded books, reading progress, bookmarks, and collections are stored locally on the device.

## Features

| Feature | Description |
| --- | --- |
| Book search | Search by title, author, or subject, with voice search support on compatible devices. |
| Browse by Subject | Explore categories such as Classics, Adventure, Fantasy, Mystery, Biography, and History. |
| Format filters | Filter results by All, PDF, or EPUB. Download-eligible PDFs appear before EPUBs; unavailable books are collapsed by default. |
| Downloads | Download supported books from their original sources, monitor progress, and read saved files offline. |
| My Library | View downloaded books, book covers, available text previews, and reading progress. |
| Collections | Organize books into custom collections, search and select multiple books, and add downloaded books directly from My Library. |
| PDF and EPUB readers | Read PDF pages and EPUB chapters inside the application. |
| Bookmarks and progress | Save reading locations, manage bookmarks, and resume reading. |
| Read aloud | Listen to extractable book text through Android Text-to-Speech. |
| Search history | Revisit, edit, remove, or clear recent searches. |
| Appearance | Choose Light, Dark, Sepia, or System mode with synchronized app and reader themes. |
| Nearby Sharing | Transfer eligible books between compatible devices, subject to redistribution and file verification checks. |
| Library lock | Optionally protect the library using Android device credentials. |

## Book Sources

| Source | Content | Integration status |
| --- | --- | --- |
| [Internet Archive](https://archive.org/) | General books, academic materials, and historical works (PDF/EPUB) | Live search; publicly exposed supported files, subject to source restrictions. |
| [Gutendex](https://gutendex.com/) | Project Gutenberg literature (EPUB) | Live search and bundled offline metadata; six reviewed editions are download-eligible. |
| [OpenStax](https://openstax.org/) | Academic textbooks (PDF) | Live publisher catalog with a ten-title local fallback. |
| [Standard Ebooks](https://standardebooks.org/) | Formatted classic literature (EPUB) | Limited individual catalog of eight listings, including two download candidates. |

Project Gutenberg is the underlying source of Gutendex's book metadata and EPUB files. Google Books, Open Library, and Green Tea Press are not active sources for new searches in this version. No Google Books API key is required.

A listed download link does not guarantee successful file delivery. Provider availability, regional copyright rules, and individual file permissions still apply.

## Technology Stack

| Technology | Purpose |
| --- | --- |
| Kotlin and Java | Application and data-processing logic |
| Jetpack Compose and Material 3 | Native Android user interface |
| Kotlin Coroutines | Asynchronous operations |
| Room 2.6.1 and SQLite | Local database and persistence |
| Android DownloadManager | File downloads and progress tracking |
| Android PdfRenderer and PDFBox | PDF rendering and text extraction |
| Android WebView | EPUB content rendering |
| Coil | Book cover and image loading |
| Android Text-to-Speech | Read-aloud functionality |
| Google Play services Nearby Connections | Eligible device-to-device book transfers |
| Gradle 8.7 / Android Gradle Plugin 8.5.2 | Build and dependency management |

## Application Architecture

OpenShelf uses a modular native Android architecture. The `app` module handles screens and user interaction, while the `backend` module handles catalog requests, download validation, and local data operations. There is no separate custom server to deploy.

```mermaid
flowchart TD
    U[User] --> A[App module: Jetpack Compose]
    A <--> B[Backend module: Kotlin and Java]
    B <--> C[External book catalogs]
    B <--> D[Room / SQLite]
    B --> E[Android DownloadManager]
    E --> F[Local PDF and EPUB files]
    F --> A
```

The local database stores download records, reading progress, bookmarks, collections, collection membership, cached search results, and catalog offers. Book files are stored separately in app-specific device storage rather than inside SQLite.

## Project Structure

```text
OpenShelf/
├── app/                     # Android UI, readers, resources and device tests
│   └── src/
│       ├── main/
│       └── androidTest/
├── backend/                 # Catalog integrations, database and download logic
│   └── src/main/
│       ├── assets/          # Bundled offline Gutenberg catalog
│       └── java/            # Kotlin and Java backend files
├── docs/                    # Verification and implementation notes
├── gradle/                  # Gradle configuration
├── schema/                  # SQLite database schema
├── .github/workflows/       # Android verification workflow
├── build.gradle.kts
├── gradle.properties
├── settings.gradle.kts
├── Setup-Windows.ps1        # Windows build, install and test script
└── README.md
```

## Getting Started

### Requirements

- Windows with PowerShell and Visual Studio Code, or an Android development environment.
- JDK 17 (JDK 21 is also supported by the Windows setup script).
- Android SDK Platform 34, Build-Tools 34.0.0, and Platform-Tools.
- Android phone or emulator running Android 7.0 (API 24) or later.
- Internet connection for the first build and online catalog operations.

### 1. Clone the repository

```powershell
git clone https://github.com/johnalbertdalangin/OpenShelf.git
cd OpenShelf
```

Open this folder in VS Code. If using the downloaded ZIP instead, extract it and open the folder containing `Setup-Windows.ps1` and `settings.gradle.kts`.

### 2. Configure the development environment

Install JDK 17 if needed:

```powershell
winget install --id Microsoft.OpenJDK.17 --exact
```

Install the required Android SDK packages and accept their licenses. The Windows script detects the default SDK location and common Java installations. For custom installations, set `JAVA_HOME` and `ANDROID_HOME` to the corresponding directories, then reopen VS Code.

### 3. Build the APK

In the project terminal, run:

```powershell
powershell -ExecutionPolicy Bypass -File .\Setup-Windows.ps1
```

The script downloads Gradle if necessary, verifies its distribution checksum, and builds the debug application.

APK output:

```text
app/build/outputs/apk/debug/app-debug.apk
```

### 4. Install and run on an Android device

Enable Developer options and USB debugging on your phone. Connect it using USB and accept the debugging authorization prompt. Alternatively, start an Android emulator.

```powershell
powershell -ExecutionPolicy Bypass -File .\Setup-Windows.ps1 -Run
```

To preserve existing local books and settings, install updates using the same application ID and signing key. Uninstalling the application may remove its local data.

## How to Use

1. Open OpenShelf and search for a book or choose a subject.
2. Select All, PDF, or EPUB to filter the results.
3. Tap **Download PDF** or **Download EPUB** on an eligible book.
4. Monitor the transfer in Downloads, then open the completed book in My Library.
5. Save bookmarks, continue reading from the saved position, or use read aloud where supported.
6. Use the book's options menu to add it to a collection, or search and select books from the collection editor.

## Download and Sharing Policy

OpenShelf distinguishes book discovery, download eligibility, and redistribution eligibility. Internet Archive search does not require a Creative Commons or public-domain label; actual file-access restrictions remain enforced. Other sources retain edition-level permission checks. Private, borrow-only, encrypted, and restricted files are not intentionally bypassed.

Nearby Sharing applies stricter rights and independent file verification checks on both devices. A publicly accessible file does not automatically establish copyright or redistribution permission. Users must follow applicable copyright law and the original providers' terms.

## Testing

Run the included Android instrumentation tests with one authorized, unlocked test device connected:

```powershell
powershell -ExecutionPolicy Bypass -File .\Setup-Windows.ps1 -Test
```

Suggested device checks:

- Search for **College Algebra 2e** or **Biology 2e** (OpenStax), **Dracula** (Gutendex), and **Emma** (Standard Ebooks).
- Test a publicly accessible Internet Archive PDF or EPUB.
- Download and open an eligible book, disconnect from the internet, and reopen it.
- Verify bookmarks, reading progress, collection selection, and theme synchronization.
- Verify Nearby Sharing with two compatible devices and a redistribution-eligible file.

Previous host verification results and their limitations are documented in [Catalog Verification](docs/VERIFICATION_CATALOG6.md) and [Collection Verification](docs/VERIFICATION_COLLECTIONS.md). Android compilation and live download verification for the latest source update remain pending in the supplied verification record; some older device tests cover retired providers.

## Current Limitations

- New online downloads depend on network conditions and the availability of external catalog services.
- Standard Ebooks has limited catalog coverage, and Feedbooks is not operational in this version.
- Gutendex downloads are limited to individually reviewed editions; other entries remain discoverable.
- A download button is based on source metadata and eligibility, not a guarantee that a server will deliver the file.
- Read aloud requires extractable text and an available Android speech engine. Scanned image-only PDFs are not supported by text extraction without OCR.
- Local library data is not automatically synchronized to a cloud account.

## Acknowledgments

OpenShelf uses publicly available catalog information and Android libraries from the providers and technologies listed above. Book content, cover artwork, and catalog metadata remain subject to their respective owners' rights and licenses.

---

<div align="center">
  <strong>OpenShelf</strong><br />
  Making digital reading more accessible, organized, and convenient.
</div>