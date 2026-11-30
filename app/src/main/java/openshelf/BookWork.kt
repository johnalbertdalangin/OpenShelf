package openshelf

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale

// Limit concurrent PDF, thumbnail and EPUB parsing work across all screens.
private val bookMutex = Mutex()
internal suspend fun <T> bookWork(action: () -> T): T = bookMutex.withLock { action() }

internal fun formatStorageBytes(bytes: Long): String {
    val n = bytes.coerceAtLeast(0)
    return when {
        n >= 1024L * 1024 * 1024 -> String.format(Locale.getDefault(), "%.1f GB", n / 1073741824.0)
        n >= 1024L * 1024 -> String.format(Locale.getDefault(), "%.1f MB", n / 1048576.0)
        n >= 1024 -> String.format(Locale.getDefault(), "%.1f KB", n / 1024.0)
        else -> "$n B"
    }
}
