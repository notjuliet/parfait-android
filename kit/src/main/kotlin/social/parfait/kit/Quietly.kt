package social.parfait.kit

import kotlin.coroutines.cancellation.CancellationException

/**
 * Tries something whose failure changes nothing worth saying (a count looked at again soon, a file that may already be
 * gone): what it gave, or nothing if it failed. Unlike `runCatching`, being called off isn't a failure here: that's passed
 * on, so whatever was waiting on it stops too, rather than carrying on as if the work had simply not worked.
 */
inline fun <T> quietly(work: () -> T): T? = try {
    work()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
}
