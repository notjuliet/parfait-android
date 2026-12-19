package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals

class PinnedOrderTest {
    private val me = "did:plc:me"

    @Test
    fun pinnedTabsTakeTheOrderGivenKeepingTheirHistory() {
        val list = TabList()
        list.setPinned(listOf(PinnedFeed.FOLLOWING, PinnedFeed(Route.Feed("at://f/1"), "One"), PinnedFeed(Route.Feed("at://f/2"), "Two")), me)
        list.open(Page(Route.Thread("at://p/a"), "a"), me)
        val ids = list.ordered(me).filter { it.pinned }.map { it.id }
        list.reorderPinned(listOf(ids[2], ids[0], ids[1]), me)
        assertEquals(listOf("Two", "Following", "One", "a"), list.ordered(me).map { it.root.title })
        assertEquals(listOf(ids[2], ids[0], ids[1]), list.ordered(me).filter { it.pinned }.map { it.id })
    }

    @Test
    fun anotherAccountsTabsStayWhereTheyAre() {
        val list = TabList()
        val other = "did:plc:other"
        list.setPinned(listOf(PinnedFeed.FOLLOWING, PinnedFeed(Route.Feed("at://f/1"), "One")), me)
        list.setPinned(listOf(PinnedFeed.FOLLOWING, PinnedFeed(Route.Feed("at://f/9"), "Nine")), other)
        val theirs = list.ordered(other).map { it.id }
        val ids = list.ordered(me).map { it.id }
        list.reorderPinned(ids.reversed(), me)
        assertEquals(listOf("One", "Following"), list.ordered(me).map { it.root.title })
        assertEquals(theirs, list.ordered(other).map { it.id })
    }

    @Test
    fun onlyPinnedSavedItemsMoveAmongTheirSlots() {
        val items = listOf(
            json("type" to "timeline", "value" to "following", "pinned" to true, "id" to "a"),
            json("type" to "feed", "value" to "at://f/saved", "pinned" to false, "id" to "b"),
            json("type" to "feed", "value" to "at://f/1", "pinned" to true, "id" to "c"),
            json("type" to "list", "value" to "at://l/1", "pinned" to true, "id" to "d"),
        )
        val next = SavedOrder.pinned(items, listOf(Route.FeedList("at://l/1"), Route.Following, Route.Feed("at://f/1")))
        assertEquals(listOf("d", "b", "a", "c"), next.map { it.str("id") })
        // A pinned one left out keeps its slot.
        val partial = SavedOrder.pinned(items, listOf(Route.Feed("at://f/1"), Route.Following))
        assertEquals(listOf("c", "b", "a", "d"), partial.map { it.str("id") })
    }
}
