package social.parfait.kit

import java.util.concurrent.ConcurrentHashMap

/** Sign-ins kept for as long as a test runs. */
class MemorySessionStore : SessionStore {
    private val kept = ConcurrentHashMap<String, OAuthSessionData>()
    override fun load(did: String) = kept[did]
    override fun save(session: OAuthSessionData) { kept[session.did] = session }
    override fun delete(did: String) { kept.remove(did) }
    override fun accounts() = kept.keys().toList()
}

/** Small things kept for as long as a test runs. */
class MemoryKeeping : Keeping {
    private val kept = ConcurrentHashMap<String, String>()
    override fun get(key: String) = kept[key]
    override fun set(key: String, value: String) { kept[key] = value }
}
