package ph.edu.openshelf.data

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

internal class CatalogUnavailable(message: String) : IOException(message)

internal class CatalogHttpError(val status: Int, val quota: Boolean = false) : IOException()

internal fun catalogFailure(source: String, error: Exception): String {
    val name = when (source) {
        "googlebooks" -> "Google Books"
        "gutendex" -> "Gutendex"
        "openlibrary" -> "Open Library"
        "archive" -> "Internet Archive"
        else -> source
    }
    val reason = when (error) {
        is CatalogUnavailable -> error.message ?: "temporarily unavailable"
        is CatalogHttpError -> when {
            error.quota || error.status == 429 -> "request limit reached"
            error.status == 401 || error.status == 403 -> "access denied (HTTP ${error.status})"
            error.status in 500..599 -> "temporarily unavailable (HTTP ${error.status})"
            else -> "HTTP ${error.status}"
        }
        is SocketTimeoutException -> "request timed out"
        is UnknownHostException -> "address could not be resolved"
        is IOException -> "connection failed"
        else -> "unexpected catalog response"
    }
    return "$name: $reason"
}
