package social.parfait.android

import java.io.IOException
import java.net.SocketTimeoutException
import social.parfait.kit.Malformed
import social.parfait.kit.XrpcError

/**
 * What went wrong, in words for people: the network's own errors name hosts and sockets, what couldn't be read names
 * fields, and a server that's failing says nothing worth reading. Bluesky's own refusals are said as it says them;
 * `otherwise`, where there's nothing better to say.
 */
fun trouble(error: Throwable, otherwise: String): String = when (error) {
    is SocketTimeoutException -> "The server took too long to answer. Try again."
    is IOException -> "Couldn't reach the server. Check the connection and try again."
    is Malformed -> otherwise
    is XrpcError -> error.message ?: if (error.status >= 500) "The server behind this isn't answering. That's usually brief." else otherwise
    else -> error.message ?: otherwise
}
