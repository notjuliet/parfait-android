package social.parfait.kit

import java.io.IOException
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Base64 as URLs and tokens carry it: `-` and `_`, no padding. */
internal val ByteArray.base64Url: String get() = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

internal fun base64UrlDecode(text: String): ByteArray = Base64.getUrlDecoder().decode(text.trimEnd('='))

private val secureRandom = SecureRandom()

/** Bytes no one could guess, for a state, a verifier, a proof's id. */
internal fun randomBytes(count: Int): ByteArray = ByteArray(count).also(secureRandom::nextBytes)

internal fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

/**
 * The key a sign-in is bound to: every request made with its tokens carries a proof signed with it
 * (DPoP), so a token taken without the key is no use to anyone. On a phone it's made in the Android
 * Keystore (in StrongBox where there is one), where it can't be read out at all, not even by the app:
 * what's kept is only its name there, which works on this phone. Elsewhere (the tests, a computer) an
 * ordinary key, kept as its bytes.
 */
@Serializable(with = DPoPKey.Serializer::class)
class DPoPKey private constructor(
    /** How it's kept: its bytes, or its name in the Keystore. */
    val stored: Stored,
    private val privateKey: PrivateKey,
    private val publicKey: ECPublicKey,
) {
    @Serializable
    sealed interface Stored {
        /** An ordinary key: its private half as PKCS #8, its public half as X.509, base64url. */
        @Serializable
        @SerialName("software")
        data class Software(val pkcs8: String, val spki: String) : Stored

        /** A key in the Android Keystore, by its alias there. */
        @Serializable
        @SerialName("keystore")
        data class Keystore(val alias: String) : Stored
    }

    /** Its public half, as a proof names it. */
    val jwk: Map<String, String>
        get() = mapOf(
            "crv" to "P-256",
            "kty" to "EC",
            "x" to coordinate(publicKey.w.affineX).base64Url,
            "y" to coordinate(publicKey.w.affineY).base64Url,
        )

    /** A signature over some bytes, as JWS has ES256 written: R then S, 32 bytes each. */
    fun sign(data: ByteArray): ByteArray {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(privateKey)
        signer.update(data)
        return derToRaw(signer.sign())
    }

    /**
     * A proof for one request: which it is, when, and for which token if any. `nonce` is the server's latest,
     * which it asks to see back.
     */
    fun proof(method: String, url: HttpUrl, nonce: String?, accessToken: String?, now: Instant = Instant.now()): String {
        // The address without its query or fragment.
        val htu = url.newBuilder().query(null).fragment(null).build().toString()
        val header = buildJsonObject {
            put("alg", "ES256")
            put("jwk", JsonObject(jwk.mapValues { JsonPrimitive(it.value) }))
            put("typ", "dpop+jwt")
        }
        val claims = buildJsonObject {
            if (accessToken != null) put("ath", sha256(accessToken.encodeToByteArray()).base64Url)
            put("htm", method)
            put("htu", htu)
            put("iat", now.epochSecond)
            put("jti", randomBytes(16).base64Url)
            if (nonce != null) put("nonce", nonce)
        }
        val signed = "${header.toString().encodeToByteArray().base64Url}.${claims.toString().encodeToByteArray().base64Url}"
        return "$signed.${sign(signed.encodeToByteArray()).base64Url}"
    }

    companion object {
        /** An ordinary key, made here. */
        fun software(): DPoPKey {
            val generator = KeyPairGenerator.getInstance("EC")
            generator.initialize(ECGenParameterSpec("secp256r1"), secureRandom)
            val pair = generator.generateKeyPair()
            return DPoPKey(
                Stored.Software(pair.private.encoded.base64Url, pair.public.encoded.base64Url),
                pair.private, pair.public as ECPublicKey,
            )
        }

        /** A key already made in the Android Keystore under `alias` (see the app's own making of one). */
        fun keystore(alias: String): DPoPKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val entry = store.getEntry(alias, null) as? KeyStore.PrivateKeyEntry
                ?: throw Malformed("no key $alias in the Keystore")
            return DPoPKey(Stored.Keystore(alias), entry.privateKey, entry.certificate.publicKey as ECPublicKey)
        }

        fun restore(stored: Stored): DPoPKey = when (stored) {
            is Stored.Software -> {
                val factory = KeyFactory.getInstance("EC")
                val private = factory.generatePrivate(PKCS8EncodedKeySpec(base64UrlDecode(stored.pkcs8)))
                val public = factory.generatePublic(X509EncodedKeySpec(base64UrlDecode(stored.spki)))
                DPoPKey(stored, private, public as ECPublicKey)
            }
            is Stored.Keystore -> keystore(stored.alias)
        }

        private fun coordinate(value: BigInteger): ByteArray {
            val bytes = value.toByteArray().dropWhile { it == 0.toByte() }.toByteArray()
            return ByteArray(32 - bytes.size) + bytes
        }

        /** A DER ECDSA signature as JWS writes it: R and S, 32 bytes each. */
        internal fun derToRaw(der: ByteArray): ByteArray {
            var at = 2
            if (der[1].toInt() and 0x80 != 0) at += der[1].toInt() and 0x7F
            fun integer(): ByteArray {
                check(der[at] == 0x02.toByte())
                val length = der[at + 1].toInt() and 0xFF
                val value = der.copyOfRange(at + 2, at + 2 + length)
                at += 2 + length
                return coordinate(BigInteger(1, value))
            }
            return integer() + integer()
        }
    }

    object Serializer : KSerializer<DPoPKey> {
        override val descriptor: SerialDescriptor = Stored.serializer().descriptor
        override fun serialize(encoder: Encoder, value: DPoPKey) = encoder.encodeSerializableValue(Stored.serializer(), value.stored)
        override fun deserialize(decoder: Decoder): DPoPKey = restore(decoder.decodeSerializableValue(Stored.serializer()))
    }
}

/** A refusal as OAuth words it. */
internal class OAuthErrorBody(val error: String, val description: String?) {
    companion object {
        fun read(answer: HttpAnswer): OAuthErrorBody? {
            val body = runCatching { ParfaitJson.parseToJsonElement(answer.text) as? JsonObject }.getOrNull() ?: return null
            return OAuthErrorBody(body.str("error") ?: return null, body.str("error_description"))
        }
    }
}

/**
 * Sends requests with their proof, keeping each server's latest nonce: a server that wants a newer one
 * says so and is asked again, once.
 */
class DPoPSender(val key: DPoPKey, private val http: OkHttpClient = Http.client) {
    enum class Server {
        /** Where sign-ins are made and tokens renewed. */
        AUTHORIZATION,

        /** An account's own server, asked with a token. */
        RESOURCE,
    }

    private val nonces = ConcurrentHashMap<String, String>()
    private val reading by lazy { Reading(http) }

    /** `once`: not signed afresh and sent again where the server's already had it (see [XrpcRequest.once]). */
    suspend fun send(request: Request, accessToken: String? = null, server: Server, once: Boolean = false): HttpAnswer {
        val url = request.url
        val origin = url.origin
        // Off the thread it's asked from: the phone's secure chip takes its time to sign.
        suspend fun sign(nonce: String?): Request = withContext(Dispatchers.IO) {
            request.newBuilder().header("DPoP", key.proof(request.method, url, nonce, accessToken)).build()
        }

        // Asked for again, it's with a proof of its own, and the latest nonce.
        suspend fun ask(nonce: String?): HttpAnswer =
            if (request.method == "GET" && !once) reading.send { sign(nonces[origin] ?: nonce) } else http.send(sign(nonce))

        val first = nonces[origin]
        var answer = ask(first)
        // Refused as a proof already seen: a request can be sent again by itself on a connection that went
        // stale, its proof with it. Signed afresh and asked once more.
        if (wasReplayed(answer)) {
            if (once) throw IOException("It got there, but no answer came back.")
            answer = ask(nonces[origin] ?: first)
        }
        val next = answer.header("DPoP-Nonce")
        if (next == null || next == first) return answer
        nonces[origin] = next
        if (!wantsNonce(answer, server)) return answer

        val retried = ask(next)
        retried.header("DPoP-Nonce")?.let { newer -> if (newer != next) nonces[origin] = newer }
        return retried
    }

    companion object {
        /** Whether a refusal was for a proof the server had already seen. */
        fun wasReplayed(answer: HttpAnswer): Boolean {
            if (answer.status != 400 && answer.status != 401) return false
            val challenge = answer.header("WWW-Authenticate")
            if (challenge != null && "invalid_dpop_proof" in challenge && challenge.contains("replay", ignoreCase = true)) return true
            val body = runCatching { ParfaitJson.parseToJsonElement(answer.text) as? JsonObject }.getOrNull() ?: return false
            val words = listOfNotNull(body.str("error"), body.str("message"), body.str("error_description")).joinToString(" ")
            return words.contains("dpop", ignoreCase = true) && words.contains("replay", ignoreCase = true)
        }

        /** Whether a refusal was only for want of the server's nonce: each kind of server says it its own way. */
        private fun wantsNonce(answer: HttpAnswer, server: Server): Boolean = when (server) {
            Server.RESOURCE -> {
                val challenge = answer.header("WWW-Authenticate")
                answer.status == 401 && challenge != null && challenge.startsWith("DPoP") &&
                    "error=\"use_dpop_nonce\"" in challenge
            }
            Server.AUTHORIZATION -> answer.status == 400 && OAuthErrorBody.read(answer)?.error == "use_dpop_nonce"
        }
    }
}
