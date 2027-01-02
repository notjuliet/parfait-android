package social.parfait.kit

import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** An account, as found from its handle or DID: which it is, and the server that holds it. */
data class Identity(
    val did: String,
    /** Its handle as its own DID document gives it, if it gives one. */
    val handle: String?,
    /** Its own server (its PDS). */
    val pds: String,
)

sealed class IdentityError(message: String) : Exception(message) {
    class UnknownHandle(handle: String) : IdentityError("No account found for @$handle.")
    class UnsupportedDid(did: String) : IdentityError("That DID method isn't supported by parfait.")
    /** Its DID document couldn't be had: refused, with the status it was refused with, or not one that can be read. */
    class NoDocument(did: String, host: String? = null, status: Int? = null) :
        IdentityError("Couldn't find the PDS for $did." + if (status != null) " $host returned $status." else "")
    class NoServer(did: String) : IdentityError("Could not find $did's PDS.")
}

/** A did:plc, as PLC makes them: 24 letters and digits of base32. */
private val plc = Regex("did:plc:[a-z2-7]{24}")

/** A did:web for a site's own domain: a host name and nothing else, no port, path or credentials to lead elsewhere. */
private val web = Regex("did:web:[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?(?:\\.[a-zA-Z0-9](?:[a-zA-Z0-9-]*[a-zA-Z0-9])?)+")

/** Finds an account's DID and server from its handle (or DID), for signing in either way. */
class IdentityResolver(
    private val http: OkHttpClient = Http.client,
    private val guest: () -> XrpcClient = { XrpcClient.guest },
) {
    suspend fun resolve(identifier: String): Identity {
        val cleaned = identifier.trim().removePrefix("@")
        val byHandle = !cleaned.startsWith("did:")
        val did = if (byHandle) didOfHandle(cleaned.lowercase()) else cleaned
        val document = document(did)
        val endpoint = document.arr("service").lenient { it }.firstOrNull {
            it.str("id")?.endsWith("#atproto_pds") == true && it.str("type") == "AtprotoPersonalDataServer"
        }?.str("serviceEndpoint")
        val pds = endpoint?.toHttpUrlOrNull()
        if (pds == null || pds.scheme != "https") throw IdentityError.NoServer(did)
        val handle = document.strings("alsoKnownAs")?.firstOrNull { it.startsWith("at://") }?.removePrefix("at://")
        // Both ways, as atproto has it: the account a handle was found to be says it's that handle too, so a
        // wrong answer about a handle can't lead to another's sign-in.
        if (byHandle && handle?.lowercase() != cleaned.lowercase()) throw IdentityError.UnknownHandle(cleaned)
        return Identity(did, handle, endpoint)
    }

    /** Asked of Bluesky's public server: it's public information, as the web app asks it. */
    private suspend fun didOfHandle(handle: String): String = try {
        guest().query("com.atproto.identity.resolveHandle", "handle" to handle).need("did")
    } catch (error: XrpcError) {
        if (error.status == 400) throw IdentityError.UnknownHandle(handle)
        throw error
    }

    private suspend fun document(did: String): JsonObject {
        val url = when {
            plc.matches(did) -> "https://plc.directory/$did"
            // Only a site's own (did:web:example.com), as atproto allows: a host name, nothing after it.
            web.matches(did) -> "https://${did.removePrefix("did:web:")}/.well-known/did.json"
            else -> throw IdentityError.UnsupportedDid(did)
        }
        val request = Request.Builder().url(url).build()
        val answer = http.send(request)
        if (answer.status != 200) throw IdentityError.NoDocument(did, request.url.host, answer.status)
        return ParfaitJson.parseToJsonElement(answer.text) as? JsonObject ?: throw IdentityError.NoDocument(did)
    }
}

/** An account's DID, from its handle or its DID: for a record's address, which Bluesky reads only by DID. */
suspend fun XrpcClient.didOf(actor: String): String {
    if (actor.startsWith("did:")) return actor
    return query("com.atproto.identity.resolveHandle", "handle" to actor).need("did")
}
