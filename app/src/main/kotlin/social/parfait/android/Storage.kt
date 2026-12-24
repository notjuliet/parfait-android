package social.parfait.android

import android.content.Context
import android.content.pm.PackageManager
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Log
import java.io.File
import java.io.IOException
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.spec.ECGenParameterSpec
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import social.parfait.kit.DPoPKey
import social.parfait.kit.Keeping
import social.parfait.kit.OAuthSessionData
import social.parfait.kit.ParfaitJson
import social.parfait.kit.SessionStore
import social.parfait.kit.quietly

/**
 * The keys a sign-in is bound to, made in the Android Keystore: in StrongBox, the phone's own secure chip,
 * where it has one, else in its trusted environment. They can't be read out at all, not even by the app;
 * what's kept is only their name there, which works on this phone alone.
 */
object KeystoreKeys {
    private const val PREFIX = "social.parfait.dpop."

    fun make(context: Context): DPoPKey {
        val alias = PREFIX + UUID.randomUUID()
        val strongBox = context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
        fun generate(inStrongBox: Boolean) {
            val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setIsStrongBoxBacked(inStrongBox)
                .build()
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore").apply { initialize(spec) }.generateKeyPair()
        }
        try {
            generate(strongBox)
        } catch (_: StrongBoxUnavailableException) {
            generate(false)
        }
        return DPoPKey.keystore(alias)
    }

    /** Lets a key go with the sign-in it was made for. */
    fun delete(key: DPoPKey) {
        val stored = key.stored as? DPoPKey.Stored.Keystore ?: return
        quietly { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(stored.alias) }
    }
}

/**
 * Small files sealed with a key of the app's own in the Keystore (AES-GCM): what's in them can only be read on
 * this phone, by this app. In the app's no-backup folder, so they never leave it either.
 */
class SealedFiles(context: Context, folder: String) {
    private val directory = File(context.noBackupFilesDir, folder).apply { mkdirs() }

    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
            }.generateKey()
    }

    private fun file(name: String) = File(directory, name.replace(Regex("[^A-Za-z0-9._-]"), "_"))

    fun read(name: String): ByteArray? {
        val sealed = file(name).takeIf { it.exists() }?.readBytes() ?: return null
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed.copyOfRange(0, 12)))
        return cipher.doFinal(sealed, 12, sealed.size - 12)
    }

    fun write(name: String, bytes: ByteArray) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val sealed = cipher.iv + cipher.doFinal(bytes)
        val target = file(name)
        val temporary = File(directory, "${target.name}.new")
        temporary.writeBytes(sealed)
        if (!temporary.renameTo(target)) {
            target.delete()
            temporary.renameTo(target)
        }
    }

    fun delete(name: String) {
        file(name).delete()
    }

    fun names(): List<String> = directory.list()?.filterNot { it.endsWith(".new") } ?: emptyList()

    private companion object {
        const val ALIAS = "social.parfait.sealed"
    }
}

/** Sign-ins sealed on the phone, each account's its own file: tokens and the name of the key they're bound to. */
class SealedSessionStore(context: Context) : SessionStore {
    private val files = SealedFiles(context, "sessions")

    override fun load(did: String): OAuthSessionData? =
        files.read(did)?.let { ParfaitJson.decodeFromString(OAuthSessionData.serializer(), it.decodeToString()) }

    override fun save(session: OAuthSessionData) =
        files.write(session.did, ParfaitJson.encodeToString(OAuthSessionData.serializer(), session).encodeToByteArray())

    override fun delete(did: String) = files.delete(did)

    override fun letGo(session: OAuthSessionData) = KeystoreKeys.delete(session.key)

    override fun accounts(): List<String> = files.names().map { it.replace('_', ':') }.filter { it.startsWith("did:") }
}

/** Something kept as JSON in the app's own files: its tabs, its drafts. */
class JsonFile<T : Any>(context: Context, name: String, private val serializer: KSerializer<T>) {
    private val file = File(context.filesDir, name)

    /** Where one that couldn't be read is put aside, rather than written over. */
    private val aside = File(context.filesDir, "$name.unread")

    /** Whether there's one put aside: what it held isn't known, nor then what of it is still wanted. */
    val hasUnread: Boolean get() = aside.exists()

    /** The latest asked to be kept, until it's written. */
    private val latest = AtomicReference<T?>()

    /** What's kept; none if there's nothing yet, or if it can't be read. */
    fun read(): T? {
        if (!file.exists()) return null
        return runCatching { ParfaitJson.decodeFromString(serializer, file.readText()) }.getOrElse { trouble ->
            Log.e("parfait", "${file.name} not read", trouble)
            file.renameTo(aside)
            null
        }
    }

    /**
     * Keeps a value, off the main thread. One write at a time, each of the latest there is: kept as fast as it's typed, an
     * older one is never written after a newer, nor two over each other.
     */
    fun keep(value: T, scope: CoroutineScope) {
        latest.set(value)
        scope.launch(Dispatchers.IO) { write() }
    }

    @Synchronized
    private fun write() {
        val value = latest.getAndSet(null) ?: return
        try {
            val temporary = File(file.parentFile, "${file.name}.new")
            temporary.writeText(ParfaitJson.encodeToString(serializer, value))
            temporary.renameTo(file)
        } catch (trouble: IOException) {
            // No room on the phone, most likely: still to be written, with whatever's kept next.
            Log.w("parfait", "${file.name} not kept", trouble)
            latest.compareAndSet(null, value)
        }
    }
}

/** Small things kept between launches, in the app's own preferences. */
class PreferencesKeeping(context: Context) : Keeping {
    private val preferences = context.getSharedPreferences("parfait", Context.MODE_PRIVATE)
    override fun get(key: String): String? = preferences.getString(key, null)
    override fun set(key: String, value: String) = preferences.edit().putString(key, value).apply()
}
