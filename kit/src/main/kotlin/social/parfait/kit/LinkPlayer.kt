package social.parfait.kit

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A link whose site has a player of its own to show in its card's place, as the web shows it (a YouTube or Vimeo video,
 * a Twitch stream, a SoundCloud, Spotify or Apple Music track): the player's address, the site, and the player's shape.
 * As the iOS app's, rule for rule.
 */
data class LinkPlayer(val src: String, val site: String, val shape: Shape) {
    sealed interface Shape {
        /** A video's, 16:9. */
        data object Wide : Shape

        /** A Short's, 9:16. */
        data object Upright : Shape

        /** A link card's picture, 1.91:1, as SoundCloud's fills. */
        data object Card : Shape

        /** A strip the height the site's player takes (Spotify's, Apple Music's). */
        data class Strip(val height: Int) : Shape
    }

    companion object {
        /** The site the players are shown on, as Twitch's asks to be told, and the page they're put in claims to be. */
        const val HOST = "parfait.social"

        /**
         * The player for a link's card, if its site has one.
         * @param dark Whether parfait is dark, for Apple Music's player to match.
         */
        fun of(link: String, dark: Boolean = false): LinkPlayer? {
            val url = link.toHttpUrlOrNull() ?: return null
            return youtube(url) ?: soundcloud(url) ?: twitch(url) ?: vimeo(url) ?: spotify(url) ?: appleMusic(url, dark)
        }

        /** The path's pieces, empty ones left out. */
        private val HttpUrl.pieces: List<String> get() = encodedPath.split('/').filter { it.isNotEmpty() }

        private fun HttpUrl.hostDropping(prefix: Regex): String = host.replaceFirst(prefix, "")

        private val digits = Regex("[0-9]+")
        private val clock = Regex("(?:([0-9]+)h)?(?:([0-9]+)m)?(?:([0-9]+)s)?")

        /** "90", "90s", "1m30s", "1h2m3s": seconds. Numbers no video is as long as count as none: a link can say anything. */
        fun seconds(time: String?): Int {
            if (time.isNullOrEmpty() || time.length > 15) return 0
            if (digits.matches(time)) return time.toIntOrNull() ?: 0
            val match = clock.matchEntire(time) ?: return 0
            val (h, m, s) = match.destructured
            val seconds = (h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)
            return if (seconds in 0..Int.MAX_VALUE) seconds.toInt() else 0
        }

        /** A YouTube video, from youtube-nocookie.com, which leaves no cookies until it plays. */
        private fun youtube(url: HttpUrl): LinkPlayer? {
            val host = url.hostDropping(Regex("^(?:www|m|music)\\."))
            var id: String? = null
            var upright = false
            if (host == "youtu.be") {
                id = url.encodedPath.drop(1)
            } else if (host == "youtube.com") {
                val split = url.encodedPath.split('/')
                val kind = split.getOrNull(1) ?: ""
                val rest = split.getOrNull(2)
                if (kind == "watch") {
                    id = url.queryParameter("v")
                } else if (kind in setOf("shorts", "live", "embed")) {
                    id = rest
                    upright = kind == "shorts"
                }
            }
            if (id == null || !Regex("[A-Za-z0-9_-]{11}").matches(id)) return null
            val start = seconds(url.queryParameter("t") ?: url.queryParameter("start"))
            return LinkPlayer(
                "https://www.youtube-nocookie.com/embed/$id?autoplay=1&playsinline=1" + if (start > 0) "&start=$start" else "",
                "YouTube", if (upright) Shape.Upright else Shape.Wide,
            )
        }

        /** What follows an artist's name on SoundCloud that's a page of theirs, not a track. */
        private val soundcloudPages = setOf(
            "tracks", "albums", "sets", "popular-tracks", "likes", "reposts", "followers", "following", "comments",
        )

        /** A SoundCloud track or playlist (/artist/track, /artist/sets/name), whole, for anyone. */
        private fun soundcloud(url: HttpUrl): LinkPlayer? {
            if (!Regex("(www\\.|m\\.)?soundcloud\\.com").matches(url.host)) return null
            val pieces = url.pieces
            val track = pieces.size == 2 && pieces[1] !in soundcloudPages
            val set = pieces.size == 3 && pieces[1] == "sets"
            if (!track && !set) return null
            val page = "https://soundcloud.com${url.encodedPath}"
            return LinkPlayer(
                "https://w.soundcloud.com/player/?url=${component(page)}" +
                    "&auto_play=true&visual=true&hide_related=true&show_comments=false&show_teaser=false",
                "SoundCloud", Shape.Card,
            )
        }

        /** Twitch's own pages, not channels: twitch.tv/directory and the like. */
        private val twitchPages = setOf(
            "directory", "videos", "search", "settings", "subscriptions", "inventory", "wallet", "drops",
            "downloads", "jobs", "turbo", "prime", "store", "login", "signup", "messages", "friends", "p",
        )

        /** A Twitch channel (live), video or clip. Twitch's player asks to be told the site it's shown on, which must be the one it is. */
        private fun twitch(url: HttpUrl): LinkPlayer? {
            val host = url.hostDropping(Regex("^(?:www|m)\\."))
            val pieces = url.pieces
            val parent = "parent=$HOST"
            val clip = when {
                host == "clips.twitch.tv" -> pieces.firstOrNull()
                host == "twitch.tv" && pieces.size > 2 && pieces[1] == "clip" -> pieces[2]
                else -> null
            }
            if (clip != null && Regex("[A-Za-z0-9_-]+").matches(clip)) {
                return LinkPlayer("https://clips.twitch.tv/embed?clip=$clip&$parent&autoplay=true", "Twitch", Shape.Wide)
            }
            if (host != "twitch.tv") return null
            if (pieces.size == 2 && pieces[0] == "videos" && digits.matches(pieces[1])) {
                val at = url.queryParameter("t")?.takeIf { Regex("[0-9hms]+").matches(it) }?.let { "&time=$it" } ?: ""
                return LinkPlayer("https://player.twitch.tv/?video=${pieces[1]}&$parent&autoplay=true$at", "Twitch", Shape.Wide)
            }
            val channel = pieces.singleOrNull() ?: return null
            if (!Regex("[A-Za-z0-9_]{3,25}").matches(channel) || channel in twitchPages) return null
            return LinkPlayer("https://player.twitch.tv/?channel=$channel&$parent&autoplay=true", "Twitch", Shape.Wide)
        }

        /** A Vimeo video: vimeo.com/123, an unlisted one's vimeo.com/123/abc, or one in a channel or group. Its player leaves no cookies to follow you by (dnt). */
        private fun vimeo(url: HttpUrl): LinkPlayer? {
            val host = url.hostDropping(Regex("^www\\."))
            val pieces = url.pieces
            var id: String? = null
            var hash: String? = null
            if (host == "player.vimeo.com" && pieces.firstOrNull() == "video") {
                id = pieces.getOrNull(1)
            } else if (host == "vimeo.com" && pieces.isNotEmpty()) {
                val first = pieces[0]
                when {
                    digits.matches(first) -> {
                        id = first
                        hash = pieces.getOrNull(1)
                    }
                    first == "channels" && pieces.size == 3 -> id = pieces[2]
                    first == "groups" && pieces.size == 4 && pieces[2] == "videos" -> id = pieces[3]
                }
            }
            if (id == null || !digits.matches(id)) return null
            val secret = (hash ?: url.queryParameter("h"))?.takeIf { Regex("[0-9a-f]+").matches(it) }?.let { "&h=$it" } ?: ""
            return LinkPlayer("https://player.vimeo.com/video/$id?autoplay=1&dnt=1$secret", "Vimeo", Shape.Wide)
        }

        /** A Spotify track, album, playlist, episode, show or artist, in Spotify's player: a strip for one track or episode, taller for the rest. */
        private fun spotify(url: HttpUrl): LinkPlayer? {
            if (url.host != "open.spotify.com") return null
            // Its pages in another language start with one: /intl-fr/track/...
            val pieces = url.pieces.filter { !it.startsWith("intl-") }
            val kinds = setOf("track", "album", "playlist", "episode", "show", "artist")
            if (pieces.size != 2 || pieces[0] !in kinds || !Regex("[A-Za-z0-9_]+").matches(pieces[1])) return null
            val single = pieces[0] == "track" || pieces[0] == "episode"
            return LinkPlayer("https://open.spotify.com/embed/${pieces[0]}/${pieces[1]}", "Spotify", Shape.Strip(if (single) 152 else 352))
        }

        /**
         * An Apple Music song, album or playlist, in Apple's player: a strip for one song (a song's page, or an album's
         * with ?i= naming one of its songs), taller for the rest. Without Apple Music signed in, it plays a preview.
         */
        private fun appleMusic(url: HttpUrl, dark: Boolean): LinkPlayer? {
            if (url.host != "music.apple.com") return null
            val pieces = url.pieces
            if (pieces.size < 2 || !Regex("[a-z]{2}").matches(pieces[0]) || pieces[1] !in setOf("album", "playlist", "song")) return null
            val song = pieces[1] == "song" || url.queryParameter("i") != null
            val embed = HttpUrl.Builder().scheme("https").host("embed.music.apple.com").encodedPath(url.encodedPath)
            for (index in 0 until url.querySize) {
                val name = url.queryParameterName(index)
                if (name != "theme") embed.addQueryParameter(name, url.queryParameterValue(index))
            }
            // In parfait's light or dark, not always light.
            embed.addQueryParameter("theme", if (dark) "dark" else "light")
            return LinkPlayer(embed.build().toString(), "Apple Music", Shape.Strip(if (song) 175 else 450))
        }

        /** As the web's encodeURIComponent has it. */
        private fun component(text: String): String = buildString {
            for (byte in text.encodeToByteArray()) {
                val char = byte.toInt().toChar()
                if (byte >= 0 && (char.isLetterOrDigit() || char in "-_.!~*'()")) append(char)
                else append("%%%02X".format(byte.toInt() and 0xFF))
            }
        }
    }
}
