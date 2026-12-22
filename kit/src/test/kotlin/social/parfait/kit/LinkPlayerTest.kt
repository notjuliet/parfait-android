package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkPlayerTest {
    private fun src(link: String, dark: Boolean = false) = LinkPlayer.of(link, dark)?.src

    @Test
    fun youtubeVideosShortsAndStarts() {
        val embed = "https://www.youtube-nocookie.com/embed/dQw4w9WgXcQ?autoplay=1&playsinline=1"
        assertEquals(embed, src("https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=abc"))
        assertEquals("$embed&start=90", src("https://youtu.be/dQw4w9WgXcQ?t=90"))
        assertEquals("$embed&start=90", src("https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=1m30s"))
        assertEquals("$embed&start=3723", src("https://music.youtube.com/watch?v=dQw4w9WgXcQ&start=1h2m3s"))
        // A start no video has, too long for a number: played from the beginning.
        assertEquals(embed, src("https://youtu.be/dQw4w9WgXcQ?t=9000000000000000000h"))
        assertEquals(embed, src("https://youtu.be/dQw4w9WgXcQ?t=999999999999h"))
        assertEquals(LinkPlayer.Shape.Upright, LinkPlayer.of("https://youtube.com/shorts/dQw4w9WgXcQ")?.shape)
        assertEquals(LinkPlayer.Shape.Wide, LinkPlayer.of("https://youtube.com/live/dQw4w9WgXcQ")?.shape)
        assertEquals("YouTube", LinkPlayer.of("https://youtube.com/watch?v=dQw4w9WgXcQ")?.site)
        // Not a video: a channel, a short id, a lookalike site.
        assertNull(src("https://www.youtube.com/@someone"))
        assertNull(src("https://youtu.be/short"))
        assertNull(src("https://notyoutube.com/watch?v=dQw4w9WgXcQ"))
    }

    @Test
    fun soundcloudTracksAndSetsOnly() {
        val track = src("https://soundcloud.com/artist/a-track")
        assertTrue(track?.startsWith("https://w.soundcloud.com/player/?url=https%3A%2F%2Fsoundcloud.com%2Fartist%2Fa-track&auto_play=true") == true, track)
        assertEquals(LinkPlayer.Shape.Card, LinkPlayer.of("https://soundcloud.com/artist/sets/an-album")?.shape)
        assertNull(src("https://soundcloud.com/artist"))
        assertNull(src("https://soundcloud.com/artist/likes"))
        assertNull(src("https://soundcloud.com/artist/a-track/comments"))
    }

    @Test
    fun twitchChannelsVideosAndClips() {
        assertEquals("https://player.twitch.tv/?channel=somestreamer&parent=parfait.social&autoplay=true", src("https://www.twitch.tv/somestreamer"))
        assertEquals("https://player.twitch.tv/?video=123456&parent=parfait.social&autoplay=true&time=1h2m", src("https://twitch.tv/videos/123456?t=1h2m"))
        assertEquals("https://clips.twitch.tv/embed?clip=FunnyClip-abc&parent=parfait.social&autoplay=true", src("https://clips.twitch.tv/FunnyClip-abc"))
        assertEquals("https://clips.twitch.tv/embed?clip=FunnyClip&parent=parfait.social&autoplay=true", src("https://twitch.tv/someone/clip/FunnyClip"))
        assertNull(src("https://twitch.tv/directory"))
        assertNull(src("https://twitch.tv/ab"))
    }

    @Test
    fun vimeoVideosWithTheirSecret() {
        assertEquals("https://player.vimeo.com/video/76979871?autoplay=1&dnt=1", src("https://vimeo.com/76979871"))
        assertEquals("https://player.vimeo.com/video/76979871?autoplay=1&dnt=1&h=abc123", src("https://vimeo.com/76979871/abc123"))
        assertEquals("https://player.vimeo.com/video/76979871?autoplay=1&dnt=1", src("https://vimeo.com/channels/staffpicks/76979871"))
        assertEquals("https://player.vimeo.com/video/76979871?autoplay=1&dnt=1&h=ff00", src("https://player.vimeo.com/video/76979871?h=ff00"))
        assertNull(src("https://vimeo.com/someone"))
    }

    @Test
    fun spotifyAndAppleMusicStrips() {
        assertEquals(LinkPlayer.of("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC"), LinkPlayer.of("https://open.spotify.com/intl-fr/track/4uLU6hMCjMI75M1A2tKUQC?si=x"))
        assertEquals(LinkPlayer.Shape.Strip(152), LinkPlayer.of("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC")?.shape)
        assertEquals(LinkPlayer.Shape.Strip(352), LinkPlayer.of("https://open.spotify.com/album/1DFixLWuPkv3KT3TnV35m3")?.shape)
        assertNull(src("https://open.spotify.com/user/someone/playlist/x"))

        assertEquals("https://embed.music.apple.com/fr/album/an-album/123?i=456&theme=dark", src("https://music.apple.com/fr/album/an-album/123?i=456", dark = true))
        assertEquals(LinkPlayer.Shape.Strip(175), LinkPlayer.of("https://music.apple.com/fr/album/an-album/123?i=456")?.shape)
        assertEquals(LinkPlayer.Shape.Strip(450), LinkPlayer.of("https://music.apple.com/us/playlist/mix/pl.abc")?.shape)
        assertNull(src("https://music.apple.com/us/artist/someone/1"))
    }

    @Test
    fun otherLinksHaveNone() {
        assertNull(LinkPlayer.of("https://example.com/watch?v=dQw4w9WgXcQ"))
        assertNull(LinkPlayer.of("not a link"))
        assertNull(LinkPlayer.of("ftp://youtube.com/watch?v=dQw4w9WgXcQ"))
    }
}
