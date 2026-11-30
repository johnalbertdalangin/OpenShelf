package ph.edu.openshelf.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.net.SocketTimeoutException
import java.net.ConnectException
import java.net.UnknownHostException

internal suspend fun <T> catalogRetry(enabled: Boolean, pause: suspend () -> Unit = { delay(1200) }, action: suspend () -> T): T {
    try { return action() } catch (e: CancellationException) { throw e }
    catch (e: Exception) {
        val transient = e is SocketTimeoutException || e is ConnectException || e is UnknownHostException ||
            (e is CatalogHttpError && e.status in 500..599)
        if (!enabled || !transient) throw e
        pause()
        return action()
    }
}
