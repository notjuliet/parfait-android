package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LinksAddressTest {
    @Test
    fun blueskyAddressesAreKnownWhateverTheirPage() {
        assertTrue(Links.isBlueskyAddress("https://bsky.app/profile/bsky.app/post/3abc"))
        assertTrue(Links.isBlueskyAddress("https://bsky.app/settings"))
        assertTrue(Links.isBlueskyAddress("https://www.parfait.social/"))
        assertTrue(Links.isBlueskyAddress("https://deer.social/profile/someone.bsky.social"))
        assertFalse(Links.isBlueskyAddress("https://example.com/profile/someone.bsky.social"))
        assertFalse(Links.isBlueskyAddress("not a link"))
    }
}
