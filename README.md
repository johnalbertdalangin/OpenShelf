# OpenShelf

**An Accessible Mobile Book Finder, Reader, and Sharing App for Legal EPUB and PDF Downloads**

## About the Project

OpenShelf is an Android application designed to help students, teachers, and general readers find, download, and read free and legal digital books.

The application brings together multiple trusted book sources into one platform, allowing users to search for books, download them for offline reading, and organize their personal library. It also provides accessibility features and book-sharing options to make reading more convenient and accessible.

## Features

- **Book Search** – Search for free and legal books by title, author, or category.
- **Legal Book Filtering** – Display only free books from approved sources with available EPUB or PDF formats.
- **Book Downloads** – Download books with background downloading and download progress tracking.
- **Offline Library** – Access downloaded books without an internet connection.
- **In-App Reader** – Read EPUB and PDF files directly within the application.
- **Bookmarks and Reading Progress** – Save bookmarks and remember the last reading position.
- **Accessibility Features** – Support text-to-speech, voice search, adjustable text sizes, and high-contrast display modes.
- **Collections** – Organize books into collections and share reading lists.
- **Book Sharing** – Share collections through links or transfer eligible book files to nearby devices.

## Technology Stack

| Component | Technology |
|---|---|
| Platform | Android |
| Programming Language | Kotlin |
| User Interface | Jetpack Compose |
| Networking | Retrofit, OkHttp |
| Data Storage | Room Database |
| Downloads | Android DownloadManager |
| PDF Reader | Android PdfRenderer |
| EPUB Reader | Readium or FolioReader |
| Text-to-Speech | Android TextToSpeech |
| Nearby Sharing | Google Nearby Connections |

## Book Sources

OpenShelf uses trusted sources of free and legal digital books, including:

- [Project Gutenberg / Gutendex](https://gutendex.com/)
- [Open Library](https://openlibrary.org/)
- [Google Books API](https://developers.google.com/books)

## Target Users

- Students
- Teachers
- General readers
- Readers with low vision
- Study groups and classrooms
- Individuals looking for free and legal reading materials

## Project Scope

OpenShelf focuses on providing an accessible mobile platform for discovering, downloading, reading, and sharing free and legal EPUB and PDF books.

The application is designed to support offline reading, reliable downloads, and accessibility features while helping users avoid unsafe websites and pirated book sources.

## Limitations

- Internet access is required to search and download books.
- Only free, public-domain, and openly licensed books are supported.
- DRM-protected books are not supported.
- Downloading large files requires sufficient device storage.
- Read-aloud functionality may not work with scanned PDFs.
- Some sharing features require internet access, permissions, or both devices to have OpenShelf installed.

## Development Team

- **John Albert Dalangin** – Project Lead / Android Developer
- **Krisdaniel Pinili** – Download, Storage, and Reader Integration; UI/UX Design, Accessibility, Testing, and Documentation
- **Ian Gabriel Sayson** – Download, Storage, and Reader Integration; UI/UX Design, Accessibility, Testing, and Documentation

## Project Status

Under Development

---

*Developed as an academic project for CS 312 – Mobile Computing, Batangas State University.*
