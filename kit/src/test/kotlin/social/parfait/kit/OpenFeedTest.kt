package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals

class OpenFeedTest {
    private val me = "did:plc:me"
    private val one = Page(Route.Feed("at://f/1"), "One")
    private val two = Page(Route.Feed("at://f/2"), "Two")

    private fun list(): TabList = TabList().apply {
        setPinned(listOf(PinnedFeed.FOLLOWING, PinnedFeed(one.route, "One")), me)
        activate(ordered(me).first().id)
    }

    @Test
    fun aPinnedFeedOpensInItsOwnTab() {
        val list = list()
        list.openFeed(one)
        assertEquals(one.route, list.activeTab?.root?.route)
        assertEquals(emptyList(), list.activeTab?.path)
        assertEquals(emptyList(), list.ordered(me).first().path)
    }

    @Test
    fun aPinnedFeedIsShownWhateverWasOpenedOverIt() {
        val list = list()
        list.openFeed(one)
        // From a page over the feed itself, and from another tab.
        list.push(Page(Route.Thread("at://p/a"), "a"))
        list.openFeed(one)
        assertEquals(one.route, list.activeTab?.current?.route)
        list.push(Page(Route.Thread("at://p/a"), "a"))
        list.activate(list.ordered(me).first().id)
        list.openFeed(one)
        assertEquals(one.route, list.activeTab?.current?.route)
    }

    @Test
    fun oneThatIsNotPinnedOpensOverThePageInFront() {
        val list = list()
        list.openFeed(two)
        assertEquals(Route.Following, list.activeTab?.root?.route)
        assertEquals(listOf(two.route), list.activeTab?.path?.map { it.route })
        // In front already: not over itself.
        list.openFeed(two)
        assertEquals(1, list.activeTab?.path?.size)
    }

    @Test
    fun pinnedByAnotherAccountItIsNotThisOnes() {
        val list = list()
        list.setPinned(listOf(PinnedFeed(two.route, "Two")), "did:plc:other")
        list.openFeed(two)
        assertEquals(me, list.activeTab?.account)
        assertEquals(listOf(two.route), list.activeTab?.path?.map { it.route })
    }
}
