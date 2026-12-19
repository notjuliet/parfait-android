package social.parfait.kit

import java.net.URLDecoder
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Links that lead to a page here: a post, a person, the people around them, a feed, a list or a starter pack, by
 * its address on bsky.app, another Bluesky client, parfait.social, or as an at:// URI or a DID. The web app's own
 * (its lib/routes.ts `pathOfLink` and `matchRoute`), rule for rule.
 */
object Links {
    /** Where a link leads. */
    sealed interface Target {
        /** Who it's of: a handle or a DID. */
        val actor: String

        data class Profile(override val actor: String) : Target
        data class People(override val actor: String, val section: PeopleSection) : Target
        data class Thread(override val actor: String, val rkey: String, val read: Boolean) : Target

        /** A post's versions, once edited, at bsky.app's address for them. */
        data class EditHistory(override val actor: String, val rkey: String) : Target
        data class Feed(override val actor: String, val rkey: String) : Target
        data class List(override val actor: String, val rkey: String) : Target
        data class StarterPack(override val actor: String, val rkey: String) : Target
    }

    /** The lists of people around an account, as their addresses name them. */
    enum class PeopleSection(val rawValue: String) {
        FOLLOWERS("followers"), FOLLOWING("following"), KNOWN_FOLLOWERS("known-followers");

        companion object {
            fun of(value: String) = entries.firstOrNull { it.rawValue == value }
        }
    }

    /** Bluesky web clients whose addresses share bsky.app's shape (/profile/…, /starter-pack/…, /start/…). */
    internal val clientHosts = setOf(
        "bsky.app", "staging.bsky.app", "main.bsky.dev", "witchsky.app", "mu.social", "deer.social",
        "blacksky.community", "reddwarf.app", "catsky.social", "tokimeki.blue", "eurosky.social",
    )

    /** Where each kind of record that's a page of its own is, by its collection: at:// to here. */
    private val recordPaths: Map<String, (String, String) -> String> = mapOf(
        "app.bsky.actor.profile" to { actor, _ -> "/$actor" },
        "app.bsky.feed.post" to { actor, rkey -> "/$actor/post/$rkey" },
        "app.bsky.feed.generator" to { actor, rkey -> "/$actor/feed/$rkey" },
        "app.bsky.graph.list" to { actor, rkey -> "/$actor/lists/$rkey" },
        "app.bsky.graph.starterpack" to { actor, rkey -> "/starter-pack/$actor/$rkey" },
    )

    /** A handle always has a dot and a DID always starts with "did:", so neither is mistaken for one of the app's own pages. */
    private fun isActor(value: String) = "." in value || value.startsWith("did:")

    /** Where a link leads here, if it's one that does. */
    fun target(link: String): Target? = path(link)?.let(::targetOfPath)

    /**
     * Whether a link is on parfait.social or a Bluesky web client, whatever page it's of: one the app may be opening
     * itself, so what it can't show goes to a browser by name rather than back to the app.
     */
    fun isBlueskyAddress(link: String): Boolean {
        val host = link.trim().toHttpUrlOrNull()?.host?.lowercase()?.removePrefix("www.") ?: return false
        return host == "parfait.social" || host in clientHosts
    }

    private val did = pattern("did:(plc:[a-z2-7]{24}|web:[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})")
    private val trailingSlashes = pattern("/+$")
    private val underOtherClient = pattern("^/(profile|starter-pack|start)/")
    private val follows = pattern("^(/[^/]+)/follows$")

    /** The page a link leads to, as the web app's address for it; nothing for one leading elsewhere, or to what isn't a page. */
    fun path(text: String): String? {
        val link = text.trim()
        if (link.isEmpty() || link.any { it.isWhitespace() }) return null
        // A DID on its own: whose it is. Only as Bluesky's are written, so nothing else is taken for one.
        if (did.matcher(link).matches()) return "/$link"
        if (link.startsWith("at://")) {
            val address = link.removePrefix("at://").split('?', '#').first()
            val parts = address.split("/")
            val actor = parts[0]
            if (actor.isEmpty() || !isActor(actor)) return null
            if (parts.size <= 1 || parts[1].isEmpty()) return "/$actor"
            val collection = parts[1]
            val rkey = parts.getOrElse(2) { "" }
            val path = recordPaths[collection] ?: return null
            if (rkey.isEmpty() && collection != "app.bsky.actor.profile") return null
            return path(actor, rkey)
        }
        val url = link.toHttpUrlOrNull() ?: return null
        if (url.host.isEmpty()) return null
        val host = url.host.lowercase().removePrefix("www.")
        val isParfait = host == "parfait.social"
        if (!isParfait && host !in clientHosts) return null
        val clean = trailingSlashes.matcher(url.encodedPath).replaceAll("")
        // Other clients put pages under /profile/, /starter-pack/ or /start/; don't mistake /robots.txt for a handle.
        if (!isParfait && underOtherClient.find(clean) == null) return null
        var path = clean.replaceFirst(Regex("^/profile(?=/)"), "").replace(Regex("%3[aA]"), ":")
        path = follows.replaceAll(path) { "${it.group(1)}/following" }
        return if (targetOfPath(path) == null) null else path
    }

    /** What a page's address here is a page of, of those a link can lead to. */
    fun targetOfPath(path: String): Target? {
        val bare = path.split('?', '#').first()
        val parts = bare.split("/").filter { it.isNotEmpty() }.map { part ->
            runCatching { URLDecoder.decode(part.replace("+", "%2B"), Charsets.UTF_8) }.getOrNull() ?: return null
        }
        return when (parts.size) {
            // The app's own pages have no dot in their names.
            1 -> if (isActor(parts[0])) Target.Profile(parts[0]) else null
            2 -> {
                val section = PeopleSection.of(parts[1])
                if (isActor(parts[0]) && section != null) Target.People(parts[0], section) else null
            }
            3 -> when {
                // A starter pack, at bsky.app's address for it, or its short one.
                parts[0] == "starter-pack" || parts[0] == "start" -> if (isActor(parts[1])) Target.StarterPack(parts[1], parts[2]) else null
                !isActor(parts[0]) -> null
                parts[1] == "post" -> Target.Thread(parts[0], parts[2], read = false)
                parts[1] == "feed" -> Target.Feed(parts[0], parts[2])
                parts[1] == "lists" -> Target.List(parts[0], parts[2])
                else -> null
            }
            4 -> when {
                !isActor(parts[0]) || parts[1] != "post" -> null
                // Its author's thread, read as one.
                parts[3] == "read" -> Target.Thread(parts[0], parts[2], read = true)
                // Its versions, once edited.
                parts[3] == "edit-history" -> Target.EditHistory(parts[0], parts[2])
                else -> null
            }
            else -> null
        }
    }
}
