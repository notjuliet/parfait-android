package social.parfait.kit

import java.net.URI
import java.net.URLDecoder

/**
 * What a link carries only to say where it was shared from, or to whom: left out when it's pasted into a post,
 * so the link and its card are the page itself. Only these, known for that alone; anything that might change
 * what opens stays. The web app's own (its lib/trackers.ts), rule for rule.
 */
object Trackers {
    private val everywhere = setOf(
        "fbclid", "gclid", "dclid", "gbraid", "wbraid", "msclkid", "yclid", "twclid", "igsh", "igshid",
        "mc_cid", "mc_eid", "mkt_tok", "_hsenc", "_hsmi", "ref_src", "ref_url",
    )

    /** By site: what's only a sharer's mark there (YouTube's and Spotify's `si`, X's `s` and `t`). */
    private val bySite = listOf(
        pattern("(^|\\.)(youtube\\.com|youtu\\.be)$") to setOf("si", "pp", "feature"),
        pattern("(^|\\.)spotify\\.com$") to setOf("si", "context"),
        pattern("(^|\\.)(x\\.com|twitter\\.com)$") to setOf("s", "t"),
    )

    private fun isTracker(name: String, host: String): Boolean =
        name.lowercase().startsWith("utm_") || name.lowercase() in everywhere ||
            bySite.any { (site, names) -> site.find(host) != null && name in names }

    /** A web address without its trackers; as it was if it has none, or isn't one. What's left of its query is kept as written. */
    fun untrackedUrl(address: String): String {
        val parts = runCatching { URI(address) }.getOrNull() ?: return address
        val host = parts.host?.lowercase() ?: return address
        val query = parts.rawQuery?.takeIf { it.isNotEmpty() } ?: return address
        val pairs = query.split("&")
        val kept = pairs.filter { pair ->
            val raw = pair.split("=", limit = 2).first()
            val name = runCatching { URLDecoder.decode(raw, Charsets.UTF_8) }.getOrDefault(raw)
            !isTracker(name, host)
        }
        if (kept.size == pairs.size) return address
        // The address as written, its query swapped. A "?" only in the fragment is the page's to read: left alone.
        val mark = address.indexOf('?').takeIf { it >= 0 } ?: return address
        val hash = address.indexOf('#')
        if (hash in 0 until mark) return address
        val fragment = address.indexOf('#', mark).takeIf { it >= 0 }?.let { address.substring(it) } ?: ""
        // Nothing but empty pieces left (a "&" at the end): no query at all, not a bare "?".
        val left = if (kept.any { it.isNotEmpty() }) "?" + kept.joinToString("&") else ""
        return address.substring(0, mark) + left + fragment
    }

    private val address = pattern("(?i)https?://[^\\s<>\"'`]+")

    /** Text with each web address in it untracked. Punctuation after one is the sentence's, and stays as it was. */
    fun untracked(text: String): String = address.replaceAll(text) { match ->
        var found = match.group()
        var after = ""
        while (found.isNotEmpty() && found.last() in ".,;:!?)]") {
            val last = found.last()
            if (last == ')' && found.count { it == '(' } >= found.count { it == ')' }) break
            after = last + after
            found = found.dropLast(1)
        }
        untrackedUrl(found) + after
    }
}
