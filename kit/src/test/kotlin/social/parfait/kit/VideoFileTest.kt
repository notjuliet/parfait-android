package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VideoFileTest {
    private fun video(playlist: String) = Embed.VideoView("bafkreivideo", playlist, null, null, null)

    @Test
    fun aVideosOwnerIsInItsStreamsAddress() {
        assertEquals("did:plc:abc", video("https://video.bsky.app/watch/did%3Aplc%3Aabc/bafkreivideo/playlist.m3u8").owner)
        assertEquals("did:web:example.com", video("https://video.cdn.example/watch/did:web:example.com/bafkreivideo/playlist.m3u8").owner)
        assertNull(video("https://video.bsky.app/watch/bafkreivideo/playlist.m3u8").owner)
    }
}
