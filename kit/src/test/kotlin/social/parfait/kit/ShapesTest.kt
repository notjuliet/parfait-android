package social.parfait.kit

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

class TabTest {
    private val me = "did:plc:me"
    private val feeds = listOf(PinnedFeed.FOLLOWING, PinnedFeed(Route.Feed("at://f/1"), "One"), PinnedFeed(Route.Feed("at://f/2"), "Two"))

    private fun thread(id: String) = Page(Route.Thread("at://p/$id"), id)

    private fun kept(list: TabList) = ParfaitJson.decodeFromString(TabList.serializer(), ParfaitJson.encodeToString(TabList.serializer(), list))

    @Test
    fun pinnedFeedsAreTabsAndTheFirstIsInFront() {
        val list = TabList()
        list.setPinned(feeds, me)
        assertEquals(listOf("Following", "One", "Two"), list.ordered(me).map { it.root.title })
        assertEquals(Route.Following, list.activeTab?.root?.route)
    }

    @Test
    fun aFeedPinnedWhileOpenBecomesItsPinnedTab() {
        val list = TabList()
        list.setPinned(feeds, me)
        list.open(Page(Route.Feed("at://f/3"), "Three"), me)
        val open = assertNotNull(list.activeTab)
        list.push(thread("b"))
        list.setPinned(feeds + PinnedFeed(Route.Feed("at://f/3"), "Three"), me)
        val threes = list.ordered(me).filter { it.root.route == Route.Feed("at://f/3") }
        assertTrue(threes.size == 1 && threes[0].pinned && threes[0].id == open.id && threes[0].path.size == 1)
        // The same page as before, so it isn't loaded again.
        assertEquals(open.root.id, threes[0].root.id)
    }

    @Test
    fun aFeedUnpinnedWhileItsReadStaysOpenAsAnyOtherTab() {
        val list = TabList()
        list.setPinned(feeds, me)
        val two = list.ordered(me).last()
        list.activate(two.id)
        list.setPinned(feeds.dropLast(1), me)
        assertEquals(two.id, list.active)
        val now = list.ordered(me)
        assertTrue(now.map { it.pinned } == listOf(true, true, false) && now[2].root.id == two.root.id)
        // Not on screen, it goes.
        list.setPinned(listOf(PinnedFeed.FOLLOWING), me)
        assertEquals(listOf("Following", "Two"), list.ordered(me).map { it.root.title })
        // Pinned again, it's the pinned one once more.
        list.setPinned(listOf(PinnedFeed.FOLLOWING, feeds[2]), me)
        assertTrue(list.ordered(me).last().id == two.id && list.ordered(me).all { it.pinned })
    }

    @Test
    fun aFeedPinnedTwiceIsOneTab() {
        val list = TabList()
        list.setPinned(feeds + feeds, me)
        assertEquals(3, list.ordered(me).size)
        list.setPinned(feeds + feeds, me)
        assertEquals(3, list.tabs.map { it.id }.toSet().size)
        assertEquals(3, list.tabs.size)
    }

    @Test
    fun aTabThatCantBeReadLeavesTheOthers() {
        val list = TabList()
        list.setPinned(feeds, me)
        list.open(thread("a"), me)
        val json = ParfaitJson.encodeToString(TabList.serializer(), list).replace("\"type\":\"thread\"", "\"type\":\"hologram\"")
        val kept = ParfaitJson.decodeFromString(TabList.serializer(), json)
        assertEquals(listOf("Following", "One", "Two"), kept.tabs.map { it.root.title })
        // The one in front is the one that couldn't be read: another comes forward.
        kept.dropRetired()
        assertNotNull(kept.activeTab)
    }

    @Test
    fun aPageWithNothingLeftOfItIsLeftForWhatItAnsweredOrTheOneBefore() {
        val list = TabList()
        list.setPinned(feeds, me)
        val a = thread("a")
        list.push(a)
        val b = thread("b")
        list.push(b)
        // What it answered is the page before already: that one, not another over it.
        list.leave(b.id, thread("a"))
        assertEquals(listOf(a.id), list.activeTab?.path?.map { it.id })
        list.leave(a.id, thread("parent"))
        assertEquals(listOf<Route>(Route.Thread("at://p/parent")), list.activeTab?.path?.map { it.route })
        list.leave(list.activeTab!!.current.id)
        assertEquals(emptyList(), list.activeTab?.path)
        // In a tab of its own: on to what it answered there, or the tab closed.
        val own = list.open(thread("c"), me)
        list.leave(list.tab(own)!!.root.id, thread("d"))
        assertEquals("d", list.tab(own)?.root?.title)
        list.push(thread("e"))
        // Under another page, it's left be.
        list.leave(list.tab(own)!!.root.id)
        assertNotNull(list.tab(own))
        list.setPath(emptyList(), own)
        list.leave(list.tab(own)!!.root.id)
        assertNull(list.tab(own))
    }

    @Test
    fun aFeedStillPinnedKeepsItsHistory() {
        val list = TabList()
        list.setPinned(feeds, me)
        val one = list.ordered(me)[1]
        list.activate(one.id)
        list.push(thread("a"))
        // Reordered, one dropped, one renamed.
        list.setPinned(listOf(PinnedFeed(Route.Feed("at://f/1"), "Uno"), PinnedFeed.FOLLOWING), me)
        val now = list.ordered(me)
        assertEquals(listOf("Uno", "Following"), now.map { it.root.title })
        assertTrue(now[0].id == one.id && now[0].path.size == 1)
        assertEquals(one.id, list.active)
    }

    @Test
    fun openedTabsFollowTheFeedsAndCloseBackToWhereYouWere() {
        val list = TabList()
        list.setPinned(feeds, me)
        val following = assertNotNull(list.active)
        val a = list.open(thread("a"), me)
        assertEquals(a, list.active)
        // Opened from a tab, right after it; in the background, without leaving.
        val b = list.open(thread("b"), me, inBackground = true)
        assertEquals(a, list.active)
        assertEquals(listOf("Following", "One", "Two", "a", "b"), list.ordered(me).map { it.root.title })
        // The same page again goes back to its tab rather than opening another.
        assertEquals(b, list.open(thread("b"), me))
        assertEquals(5, list.tabs.size)

        list.close(b)
        assertEquals(a, list.active)
        list.close(a)
        assertEquals(following, list.active)
        // A pinned feed can't be closed.
        list.close(following)
        assertEquals(3, list.tabs.size)
    }

    @Test
    fun openingAPinnedFeedGoesToIt() {
        val list = TabList()
        list.setPinned(feeds, me)
        val id = list.open(Page(Route.Feed("at://f/2"), "Two"), me)
        assertEquals(true, list.tab(id)?.pinned)
        assertTrue(list.active == id && list.tabs.size == 3)
    }

    @Test
    fun neighboursStayWithinAnAccount() {
        val list = TabList()
        list.setPinned(listOf(PinnedFeed.DISCOVER), "did:plc:other")
        list.setPinned(feeds, me)
        val other = list.ordered("did:plc:other")
        val own = list.ordered(me)
        assertNull(list.neighbour(own[0].id, -1))
        assertEquals(own[1].id, list.neighbour(own[0].id, 1)?.id)
        assertNull(list.neighbour(other[0].id, 1))
        assertNull(list.neighbour(own[2].id, 1))
    }

    @Test
    fun tabsSurviveBeingKept() {
        val list = TabList()
        list.setPinned(feeds, me)
        list.open(thread("a"), me)
        assertEquals(list, kept(list))
    }

    @Test
    fun twoTabsAreShownSideBySideAndNeverTheSameOne() {
        val list = TabList()
        list.setPinned(feeds, me)
        val order = list.ordered(me)
        list.activate(order[1].id)
        list.activate(order[0].id)
        assertEquals(order[0].id, list.shown(TabList.Side.TRAILING, alone = true)?.id)

        assertFalse(list.sideBySide)
        list.openBeside(order[1].id)
        assertTrue(list.sideBySide)
        assertEquals(order[0].id, list.shown(TabList.Side.LEADING, alone = false)?.id)
        assertEquals(order[1].id, list.shown(TabList.Side.TRAILING, alone = false)?.id)

        // Using the other side brings its tab to the front; neither moves.
        list.focus(TabList.Side.TRAILING)
        assertEquals(order[1].id, list.active)
        assertEquals(order[0].id, list.shown(TabList.Side.LEADING, alone = false)?.id)
        assertEquals(order[1].id, list.shown(TabList.Side.TRAILING, alone = false)?.id)
        assertEquals(order[1].id, list.shown(TabList.Side.LEADING, alone = true)?.id)

        // Stepping on from it passes over the one shown across.
        val across = list.across(TabList.Side.TRAILING, alone = false)?.id
        assertNull(list.neighbour(order[1].id, -1, across))
        assertEquals(order[2].id, list.neighbour(order[1].id, 1, across)?.id)

        // Picking the one across swaps which is in front, in place.
        list.activate(order[0].id)
        assertTrue(list.active == order[0].id && list.beside == order[1].id)
        assertEquals(order[0].id, list.shown(TabList.Side.LEADING, alone = false)?.id)
    }

    @Test
    fun aTabOpenedBesideTakesTheOtherSideAndClosingItFallsBack() {
        val list = TabList()
        list.setPinned(feeds, me)
        val order = list.ordered(me)
        val first = list.open(thread("b"), me, inBackground = true)
        list.showBeside(first)
        assertTrue(!list.sideBySide && list.beside == null)

        list.openBeside(order[1].id)
        val opened = list.open(thread("a"), me, inBackground = true)
        list.showBeside(opened)
        assertEquals(opened, list.shown(TabList.Side.TRAILING, alone = false)?.id)
        assertEquals(Route.Following, list.activeTab?.root?.route)

        list.close(opened)
        assertTrue(list.beside == null && !list.sideBySide)
        list.openBeside(order[1].id)
        assertEquals("One", list.shown(TabList.Side.TRAILING, alone = false)?.root?.title)
        assertEquals(list, kept(list))
    }

    @Test
    fun eitherOfTwoShownAloneEndsSideBySide() {
        val list = TabList()
        list.setPinned(feeds, me)
        val order = list.ordered(me)
        list.activate(order[0].id)
        list.openBeside(order[1].id)
        list.showAlone(order[1].id)
        assertTrue(list.active == order[1].id && !list.sideBySide)
        assertNotNull(list.tab(order[0].id))

        list.openBeside(order[0].id)
        assertEquals(order[1].id, list.shown(TabList.Side.LEADING, alone = false)?.id)
        assertEquals(order[0].id, list.shown(TabList.Side.TRAILING, alone = false)?.id)
        list.showAlone(order[1].id)

        list.openBeside(order[2].id)
        list.showAlone(order[1].id)
        assertTrue(list.active == order[1].id && !list.sideBySide)

        list.openBeside(order[0].id)
        val kept = kept(list)
        assertTrue(kept == list && kept.sideBySide)
    }

    @Test
    fun aDraftsTabSavedBeforeIsDroppedAsItsRead() {
        val list = TabList()
        list.setPinned(feeds, me)
        val reading = assertNotNull(list.active)
        list.open(Page(Route.Drafts, "Drafts"), me, inBackground = true)
        val count = list.tabs.size
        list.dropRetired()
        assertEquals(count - 1, list.tabs.size)
        assertTrue(list.tabs.none { it.root.route == Route.Drafts } && list.active == reading)
    }

    @Test
    fun aPageParfaitNamesGoesByWhatItsCalledNow() {
        val list = TabList()
        list.setPinned(feeds, me)
        val chats = list.openPlace(Tab.Place.CHATS, Page(Route.Chats, "Chats"), me)
        val settings = list.openPlace(Tab.Place.SETTINGS, Page(Route.Settings, "Settings"), me)
        list.push(Page(Route.SettingsPart(SettingsSection.CHAT), "Chats"))
        val others = list.ordered(me)
        list.dropRetired()
        assertEquals("Chat", list.tab(chats)?.root?.title)
        assertEquals(listOf("Settings", "Chat"), list.tab(settings)?.let { listOf(it.root.title, it.current.title) })
        assertEquals(others, list.ordered(me))
    }

    @Test
    fun placesAreNeitherTabsNorInOneAndBackGoesWhereYouCameFrom() {
        val list = TabList()
        list.setPinned(feeds, me)
        val one = list.ordered(me)[1]
        list.activate(one.id)
        val chats = list.openPlace(Tab.Place.CHATS, Page(Route.Chats, "Chat"), me)
        assertEquals(chats, list.active)
        assertTrue(list.ordered(me).none { it.id == chats })
        assertEquals(true, list.tab(one.id)?.path?.isEmpty())
        assertEquals(one.id, list.cameFrom(chats)?.id)
        assertEquals(one.id, list.neighbour(chats, -1)?.id)
        assertNull(list.neighbour(chats, 1))
        val bell = list.openPlace(Tab.Place.NOTIFICATIONS, Page(Route.Notifications, "Notifications"), me)
        assertEquals(one.id, list.cameFrom(bell)?.id)
        list.activate(one.id)
        list.push(thread("a"))
        assertEquals(chats, list.openPlace(Tab.Place.CHATS, Page(Route.Chats, "Chat"), me))
        assertEquals(1, list.tabs.count { it.place == Tab.Place.CHATS })
        assertEquals(true, list.tab(chats)?.path?.isEmpty())
        list.setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST)
        list.activateLast(TabList.GUEST)
        list.activateLast(me)
        assertEquals(chats, list.active)
    }

    @Test
    fun aPlaceNeverGoesBackToTheTabBesideIt() {
        val list = TabList()
        list.setPinned(feeds, me)
        val order = list.ordered(me)
        list.openBeside(order[1].id)
        list.activate(order[2].id)
        val saved = list.openPlace(Tab.Place.SAVED, Page(Route.Saved, "Saved"), me)
        assertEquals(order[1].id, list.beside)
        assertEquals(order[2].id, list.cameFrom(saved)?.id)
        assertEquals(order[0].id, list.cameFrom(saved, besides = order[2].id)?.id)
    }

    @Test
    fun aNewTabIsGoneToAndBackClosesItWhereItWasOpened() {
        val list = TabList()
        list.setPinned(feeds, me)
        val one = list.ordered(me)[1].id
        list.activate(one)
        assertNull(list.openedFrom(one))
        val a = list.openNew(thread("a"), me)
        assertEquals(a, list.active)
        assertEquals(one, list.openedFrom(a)?.id)
        // One opened from it, closed again: back from the first is still to the feed.
        val b = list.openNew(thread("b"), me)
        assertEquals(a, list.openedFrom(b)?.id)
        list.activate(a)
        list.close(b)
        assertEquals(one, list.openedFrom(a)?.id)
        // The notifications looked at between don't come into it, nor another account.
        list.openPlace(Tab.Place.NOTIFICATIONS, Page(Route.Notifications, "Notifications"), me)
        list.setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST)
        list.activateLast(TabList.GUEST)
        list.activate(a)
        assertEquals(one, list.openedFrom(a)?.id)
        assertEquals(one, kept(list).openedFrom(a)?.id)
        // Come to from another tab since, it's a tab like any other.
        list.activate(list.ordered(me)[2].id)
        list.activate(a)
        assertNull(list.openedFrom(a))
    }

    @Test
    fun aNewTabFromAPlaceGoesBackToIt() {
        val list = TabList()
        list.setPinned(feeds, me)
        val bell = list.openPlace(Tab.Place.NOTIFICATIONS, Page(Route.Notifications, "Notifications"), me)
        val a = list.openNew(thread("a"), me)
        assertEquals(bell, list.openedFrom(a)?.id)
        list.openBeside(bell)
        assertNull(list.openedFrom(a))
    }

    @Test
    fun aNewTabIsOneAlreadyOpenUnlessItsTheOneInFront() {
        val list = TabList()
        list.setPinned(feeds, me)
        val following = assertNotNull(list.active)
        val a = list.open(thread("a"), me, inBackground = true)
        assertEquals(a, list.openNew(thread("a"), me))
        assertEquals(a, list.active)
        list.activate(following)
        list.push(thread("b"))
        val b = list.openNew(thread("b"), me)
        assertTrue(b != following && list.active == b)
        assertEquals(Route.Thread("at://p/b"), list.tab(following)?.current?.route)
    }

    @Test
    fun signingOutClosesAnAccountsTabs() {
        val list = TabList()
        list.setPinned(feeds, me)
        list.setPinned(listOf(PinnedFeed.DISCOVER), TabList.GUEST)
        list.removeAccount(me)
        assertEquals(1, list.tabs.size)
        assertEquals(TabList.GUEST, list.activeTab?.account)
    }
}

class FeedSliceTest {
    /** A post by someone, answering another if it does: its thread's start given, or the post answered taken for it. */
    private fun post(n: Int, by: String = "did:plc:a", answering: Int? = null, root: Int? = null, followed: Boolean = false, minutes: Int = 0): PostView {
        val reply = answering?.let {
            """, "reply": { "root": { "uri": "at://x/app.bsky.feed.post/${root ?: it}", "cid": "c" },
                         "parent": { "uri": "at://x/app.bsky.feed.post/$it", "cid": "c" } }"""
        } ?: ""
        val viewer = if (followed) """, "viewer": { "following": "at://me/app.bsky.graph.follow/1" }""" else ""
        val at = "2026-11-27T05:%02d:00.000Z".format(minutes)
        return post(
            """{ "uri": "at://x/app.bsky.feed.post/$n", "cid": "c",
              "author": { "did": "$by", "handle": "h.test"$viewer },
              "record": { "text": "$n", "createdAt": "$at"$reply },
              "indexedAt": "$at" }"""
        )
    }

    private fun entry(post: PostView, parent: PostView? = null, root: PostView? = null): FeedViewPost {
        parent ?: return FeedViewPost(post)
        return FeedViewPost(post, reply = FeedViewPost.ReplyContext(FeedViewPost.Node.Post(root ?: parent), FeedViewPost.Node.Post(parent)))
    }

    private val PostView.n: String get() = uri.last().toString()

    @Test
    fun anEntryAFeedBringsAgainOnALaterPageIsShownOnce() {
        val (a, b, c) = listOf(1, 2, 3).map { entry(post(it, minutes = it)) }
        val first = FeedSlices.group(listOf(a, b))
        assertEquals(listOf(a.id, b.id, c.id), FeedSlices.group(listOf(a, b, a, c, b), first).map { it.id })
    }

    @Test
    fun aReplyIsShownUnderWhatItAnswersAndNothingTwice() {
        val start = post(1)
        val answer = post(2, answering = 1)
        val slices = FeedSlices.group(listOf(entry(answer, start), entry(start), entry(post(9))))
        assertEquals(listOf("2", "9"), slices.map { it.item.post.n })
        assertTrue(slices[0].above.map { it.uri } == listOf(start.uri) && !slices[0].skipped)
    }

    @Test
    fun aConversationInSeparateEntriesReadsAsOne() {
        val one = post(1)
        val two = post(2, answering = 1)
        val three = post(3, answering = 2, root = 1)
        val slices = FeedSlices.group(listOf(entry(three, two, one), entry(two, one)))
        assertTrue(slices.size == 1 && slices[0].above.map { it.n } == listOf("1", "2") && !slices[0].skipped)
    }

    @Test
    fun aThreadJustSentIsOneRowOverWhatWasThere() {
        val me = "did:plc:me"
        val thread = listOf(post(1, me), post(2, me, answering = 1), post(3, me, answering = 2, root = 1))
        val entries = FeedViewPost.ofThread(thread)
        assertEquals(listOf("3", "2", "1"), entries.map { it.post.n })
        // Kept by Following, with replies hidden too: it's one's own.
        assertTrue(entries.all { FeedTuning.FOLLOWING.keeps(it, me, HomeView(hideReplies = true)) })
        val before = FeedSlices.group(listOf(entry(post(9))))
        val slices = FeedSlices.group(entries + entry(post(9)), before)
        assertEquals(listOf("3", "9"), slices.map { it.item.post.n })
        assertTrue(slices[0].above.map { it.n } == listOf("1", "2") && !slices[0].skipped && slices[0].topAnswers == null)
        // One post alone, as it is.
        assertEquals(listOf(FeedViewPost(thread[0])), FeedViewPost.ofThread(thread.take(1)))
    }

    @Test
    fun aThreadJustSentIsWaitedForWhole() = runTest {
        fun view(n: Int) = """{ "uri": "at://x/app.bsky.feed.post/$n", "cid": "c", "author": { "did": "did:plc:me", "handle": "h.test" },
            "record": { "text": "$n", "createdAt": "2026-11-27T05:00:00.000Z" }, "indexedAt": "2026-11-27T05:00:00.000Z" }"""
        val uris = listOf(1, 2, 3).map { "at://x/app.bsky.feed.post/$it" }
        // Nothing yet, then all but the second, then all, in no order.
        val answers = ArrayDeque(listOf(emptyList(), listOf(3, 1), listOf(3, 2, 1)))
        val server = Recorder { 200 to """{ "posts": [${answers.removeFirst().joinToString { view(it) }}] }""" }
        assertEquals(listOf("1", "2", "3"), XrpcClient(server).arrived(uris).map { it.n })
        assertEquals(3, server.sent.size)
        // One that never comes: those before it.
        val short = Recorder { 200 to """{ "posts": [${view(3)}, ${view(1)}] }""" }
        assertEquals(listOf("1"), XrpcClient(short).arrived(uris).map { it.n })
    }

    @Test
    fun aGapIsMarkedAndWhatIsLeftOutEndsTheChain() {
        val one = post(1)
        val five = post(5, answering = 4, root = 1)
        val six = post(6, answering = 5, root = 1)
        val gapped = FeedSlices.group(listOf(entry(six, five, one)))
        assertTrue(gapped[0].above.map { it.n } == listOf("1", "5") && gapped[0].skipped)
        val alone = FeedSlices.group(listOf(entry(six, five, one))) { it.uri != five.uri }
        assertTrue(alone[0].above.isEmpty())
    }

    @Test
    fun rowsAlreadyShownKeepTheirShapeAsMoreComeIn() {
        val one = post(1)
        val four = post(4, answering = 1)
        val five = post(5, answering = 4, root = 1)
        val six = post(6, answering = 5, root = 1)
        val first = FeedSlices.group(listOf(entry(six, five, one)))
        assertTrue(first[0].above.map { it.n } == listOf("1", "5") && first[0].skipped)
        val both = listOf(entry(six, five, one), entry(four, one))
        assertEquals(listOf("1", "4", "5"), FeedSlices.group(both)[0].above.map { it.n })
        val kept = FeedSlices.group(both, first)
        assertTrue(kept[0].above.map { it.n } == listOf("1", "5") && kept[0].skipped)
        assertTrue(kept.map { it.item.post.n } == listOf("6", "4") && kept[1].above.isEmpty())
    }

    @Test
    fun aLongChainFoldsItsMiddle() {
        val posts = mutableListOf(post(1))
        for (n in 2..7) posts += post(n, answering = n - 1, root = 1)
        val entries = (1 until posts.size).reversed().map { entry(posts[it], posts[it - 1], posts[0]) }
        val slice = FeedSlices.group(entries).first()
        assertTrue(slice.above.size == 6 && slice.foldedCount == 3)
        assertEquals(listOf(false, true, true, true, false, false), (0 until 6).map(slice::folds))
    }

    @Test
    fun followingKeepsOnlyRepliesYoudFollow() {
        val me = "did:plc:me"
        val stranger = post(1, "did:plc:s")
        val friend = post(2, "did:plc:f", followed = true)
        val friendToStranger = post(3, "did:plc:f", answering = 1, followed = true)
        val friendToFriend = post(4, "did:plc:g", answering = 2, followed = true)
        val ownThread = post(5, "did:plc:f", answering = 2, followed = true)
        val strangerToFriend = post(6, "did:plc:s", answering = 2)
        val tuning = FeedTuning.FOLLOWING
        assertTrue(tuning.keeps(entry(friend), me))
        assertFalse(tuning.keeps(entry(friendToStranger, stranger), me))
        assertTrue(tuning.keeps(entry(friendToFriend, friend), me))
        assertTrue(tuning.keeps(entry(ownThread, friend), me))
        assertFalse(tuning.keeps(entry(strangerToFriend, friend), me))
        assertFalse(tuning.keeps(FeedViewPost(friendToFriend), me))
        assertTrue(FeedTuning.CUSTOM.keeps(entry(friendToStranger, stranger), me))
    }

    @Test
    fun aPinMadeHereIsLaidOverAProfile() {
        val old = post(1, minutes = 10)
        val a = post(2, minutes = 40)
        val b = post(3, minutes = 30)
        val c = post(4, minutes = 20)
        val shown = listOf(
            FeedSlice(FeedViewPost(old, FeedViewPost.Reason.Pin)), FeedSlice(FeedViewPost(a)),
            FeedSlice(FeedViewPost(b)), FeedSlice(FeedViewPost(c)),
        )
        fun texts(slices: List<FeedSlice>) = slices.map { (if (it.item.reason == FeedViewPost.Reason.Pin) "*" else "") + it.item.post.record.text }
        assertEquals(listOf("*3", "2", "4", "1"), texts(FeedSlice.pinning(shown, b)))
        assertEquals(listOf("2", "3", "4", "1"), texts(FeedSlice.pinning(shown, null)))
    }
}

class FormattingTest {
    /** A facet over the first place some words are, by what it is. */
    private fun facet(words: String, text: String, feature: Facet.Feature): Facet {
        val start = utf8Length(text, 0, text.indexOf(words))
        return Facet(Facet.ByteSlice(start, start + words.encodeToByteArray().size), listOf(feature))
    }

    private fun format(kind: FormatKind) = Facet.Feature.Format(kind)

    @Test
    fun formattingIsShownWithoutItsMarkers() {
        val text = "so **very** _nice_ and ~~bad~~ `x = 1` 🍨"
        val pieces = RichText.pieces(
            text,
            listOf(
                facet("very", text, format(FormatKind.BOLD)), facet("nice", text, format(FormatKind.ITALIC)),
                facet("bad", text, format(FormatKind.STRIKETHROUGH)), facet("x = 1", text, format(FormatKind.CODE)),
            ),
        )
        assertEquals("so very nice and bad x = 1 🍨", pieces.joinToString("") { it.text })
        assertEquals(setOf(FormatKind.BOLD), pieces.first { it.text == "very" }.kinds)
        assertEquals(setOf(FormatKind.CODE), pieces.first { it.text == "x = 1" }.kinds)
        val bare = RichText.pieces("plain bold", listOf(facet("bold", "plain bold", format(FormatKind.BOLD))))
        assertTrue(bare.map { it.text } == listOf("plain ", "bold") && bare[1].kinds == setOf(FormatKind.BOLD))
    }

    @Test
    fun aLinkInsideBoldIsBoth() {
        val text = "**see https://a.test now**"
        val pieces = RichText.pieces(
            text,
            listOf(facet("see https://a.test now", text, format(FormatKind.BOLD)), facet("https://a.test", text, Facet.Feature.Link("https://a.test"))),
        )
        assertEquals(listOf("see ", "https://a.test", " now"), pieces.map { it.text })
        assertTrue(pieces.all { it.kinds == setOf(FormatKind.BOLD) })
        assertTrue(pieces[1].feature == Facet.Feature.Link("https://a.test") && pieces[0].feature == null)
    }

    @Test
    fun aSpoilerIsShiftedBackAndKeptTogether() {
        assertEquals("Fancr xvyyf 97!", RichText.shift("Snape kills 42!"))
        assertEquals("Snape kills 42!", RichText.shift(RichText.shift("Snape kills 42!")))
        val text = "the end: ||Fancr xvyyf|| ok"
        val pieces = RichText.pieces(text, listOf(facet("Fancr xvyyf", text, format(FormatKind.SPOILER))))
        assertEquals(listOf("the end: ", "Snape kills", " ok"), pieces.map { it.text })
        assertTrue(pieces[1].spoiler == 0 && pieces[0].spoiler == null)
    }

    @Test
    fun codeBlocksAreSetApart() {
        val text = "look:\n```swift\nlet a = 1\nlet b = 2\n```\nand **that**"
        val chunks = RichText.chunks(text, listOf(facet("that", text, format(FormatKind.BOLD))))
        assertEquals(3, chunks.size)
        assertEquals(RichTextChunk.Words(listOf(RichTextPiece("look:"))), chunks[0])
        assertEquals(RichTextChunk.Code("swift", "let a = 1\nlet b = 2"), chunks[1])
        assertEquals(RichTextChunk.Words(listOf(RichTextPiece("and "), RichTextPiece("that", kinds = setOf(FormatKind.BOLD)))), chunks[2])
        assertEquals(listOf<RichTextChunk>(RichTextChunk.Words(listOf(RichTextPiece("a ``` b")))), RichText.chunks("a ``` b", null))
    }

    @Test
    fun aFormattingFacetIsReadAndWritten() {
        val json = """{"index":{"byteStart":0,"byteEnd":4},"features":[{"${'$'}type":"social.parfait.richtext.facet#spoiler"},{"${'$'}type":"social.parfait.richtext.facet#sparkle"}]}"""
        val facet = Facet.read(ParfaitJson.parseToJsonElement(json) as JsonObject)
        assertEquals(listOf(format(FormatKind.SPOILER), Facet.Feature.Unknown("social.parfait.richtext.facet#sparkle")), facet.features)
        assertTrue("social.parfait.richtext.facet#spoiler" in facet.json.toString())
    }

    @Test
    fun pcktsFormattingIsRead() {
        val json = """{"index":{"byteStart":0,"byteEnd":4},"features":[{"${'$'}type":"blog.pckt.richtext.facet#underline"},{"${'$'}type":"blog.pckt.richtext.facet#bold"},{"${'$'}type":"blog.pckt.richtext.facet#spoiler"},{"${'$'}type":"social.parfait.richtext.facet#highlight"}]}"""
        val read = Facet.read(ParfaitJson.parseToJsonElement(json) as JsonObject)
        assertEquals(
            listOf(
                format(FormatKind.UNDERLINE), format(FormatKind.BOLD), Facet.Feature.Unknown("blog.pckt.richtext.facet#spoiler"),
                Facet.Feature.Unknown("social.parfait.richtext.facet#highlight"),
            ),
            read.features,
        )
        assertTrue("blog.pckt.richtext.facet#underline" in read.json.toString())
        val pieces = RichText.pieces("look here", listOf(Facet(Facet.ByteSlice(0, 4), listOf(format(FormatKind.HIGHLIGHT)))))
        assertEquals(listOf("look", " here"), pieces.map { it.text })
        assertEquals(setOf(FormatKind.HIGHLIGHT), pieces.first().kinds)
    }

    @Test
    fun aLinksAddressIsShownBare() {
        assertEquals("example.com", RichText.bare("https://www.example.com/"))
        assertEquals("example.com/a/b", RichText.bare("HTTP://example.com/a/b/"))
        assertEquals("example.com/?a=b/", RichText.bare("https://example.com/?a=b/"))
        assertEquals("example.com/#/", RichText.bare("https://example.com/#/"))
        assertEquals("example.com/long-pa…", RichText.bare("example.com/long-pa…"))
    }

    @Test
    fun lonePunctuationStaysWithItsWord() {
        val nb = " "
        val join = "⁠"
        assertEquals("so sad$nb:$join(", RichText.unbroken("so sad :("))
        assertEquals("quoi$nb? oui", RichText.unbroken("quoi ? oui"))
        assertEquals("this$nb— that", RichText.unbroken("this — that"))
        assertEquals("* * *", RichText.unbroken("* * *"))
        assertEquals("==========", RichText.unbroken("=========="))
        assertEquals("yes 👍🏽", RichText.unbroken("yes 👍🏽"))
        assertEquals("👍🏽$nb!", RichText.unbroken("👍🏽 !"))
        assertEquals("$nb:", RichText.unbroken(" :", before = "sad", after = "("))
        assertEquals("nothing here", RichText.unbroken("nothing here"))
    }
}

class ThreadShapeTest {
    private fun item(n: Int, depth: Int, by: String = "did:plc:a", more: Int = 0, hidden: Boolean = false, kind: String = "threadItemPost") = """
        { "uri": "at://x/app.bsky.feed.post/$n", "depth": $depth,
          "value": { "${'$'}type": "app.bsky.unspecced.defs#$kind", "moreReplies": $more, "hiddenByThreadgate": $hidden,
                     "moreParents": ${n == 1 && depth < 0},
                     "post": { "uri": "at://x/app.bsky.feed.post/$n", "cid": "c",
                               "author": { "did": "$by", "handle": "h.test" },
                               "record": { "${'$'}type": "app.bsky.feed.post", "text": "$n", "createdAt": "2026-11-27T05:00:00.000Z" },
                               "indexedAt": "2026-11-27T05:00:00.000Z" } } }
    """

    private fun page(vararg items: String, other: Boolean = false) =
        ThreadPage.read(ParfaitJson.parseToJsonElement("""{ "hasOtherReplies": $other, "thread": [${items.joinToString(", ")}] }""") as JsonObject)

    @Test
    fun aThreadIsReadAsBranches() {
        val page = page(
            item(1, -2), item(2, -1, kind = "threadItemBlocked"), item(3, 0, "did:plc:op"),
            item(4, 1), item(5, 2), item(6, 3, more = 4), item(7, 1, hidden = true), item(8, 2),
            item(9, 1, "did:plc:op"), item(10, 1), item(11, 2), item(12, 2), other = true,
        )
        assertTrue(page.hasOtherReplies)
        val shape = ThreadShape.of(page.thread)
        assertTrue(shape.above.map { it.uri.last().toString() } == listOf("1", "2") && shape.above[1].post == null && shape.startsHigher)
        assertTrue(shape.focus?.uri?.endsWith("/3") == true)
        assertEquals(listOf(listOf("9"), listOf("4", "5", "6"), listOf("10", "11")), shape.branches.map { branch -> branch.posts.map { it.record.text } })
        assertEquals(listOf(0, 4, 0), shape.branches.map { it.more })
    }

    @Test
    fun repliesKeepTheOrderTheyWereSeenIn() {
        fun shape(order: List<Int>) = ThreadShape.of(page(*(listOf(item(3, 0)) + order.map { item(it, 1) }).toTypedArray()).thread)
        val before = shape(listOf(4, 5, 6))
        val after = shape(listOf(6, 7, 4, 5)).keeping(before.replyOrder)
        assertEquals(listOf("4", "5", "6", "7"), after.branches.map { it.posts[0].record.text })
        assertEquals(listOf("4", "5", "6", "7"), after.tree.map { it.post.record.text })
    }

    @Test
    fun repliesToBeHiddenGoApartWithWhatsUnderThem() {
        val shape = ThreadShape.of(
            page(item(3, 0, "did:plc:op"), item(4, 1, "did:plc:bot"), item(5, 2), item(6, 1), item(7, 2, "did:plc:bot"), item(8, 3, more = 2), item(9, 2), item(10, 1)).thread
        )
        fun text(posts: List<PostView>) = posts.map { it.record.text }
        val hides = { post: PostView -> post.author.did == "did:plc:bot" }
        // As conversations: one that starts with it goes whole, one with it further down ends before it.
        val (talk, apart) = shape.without(asTree = false, hides)
        assertEquals(listOf(listOf("6"), listOf("10")), talk.branches.map { text(it.posts) })
        assertEquals(listOf(0, 0), talk.branches.map { it.more })
        assertEquals(listOf("4", "7"), text(apart))
        // As a tree, the other replies to the same post stay.
        val (tree, under) = shape.without(asTree = true, hides)
        assertEquals(listOf("6", "10"), text(tree.tree.map { it.post }))
        assertEquals(listOf("9"), text(tree.tree[0].replies.map { it.post }))
        assertEquals(listOf("4", "7"), text(under))
        // With none to hide, it's the same.
        assertEquals(shape to emptyList(), shape.without(asTree = false) { false })
    }

    @Test
    fun aThreadIsReadAsATree() {
        val tree = ThreadShape.of(
            page(
                item(3, 0, "did:plc:op"), item(4, 1), item(5, 2), item(6, 3, more = 4), item(13, 2),
                item(7, 1, hidden = true), item(8, 2), item(9, 1, "did:plc:op"),
                item(10, 1), item(11, 2, kind = "threadItemNotFound"), item(12, 3), item(14, 2),
            ).thread
        ).tree
        fun text(nodes: List<ThreadShape.Node>): List<String> = nodes.map { node ->
            node.post.record.text + if (node.replies.isEmpty()) "" else "(" + text(node.replies).joinToString(" ") + ")"
        }
        assertEquals(listOf("9", "4(5(6) 13)", "10(14)"), text(tree))
        assertEquals(4, tree[1].replies[0].replies[0].more)
    }
}

class WrittenTest {
    private suspend fun sent(written: String) = Compose.richText(written) { if (it == "juliet.paris") "did:plc:j" else null }

    /** What each facet covers, as words, with what it is. */
    private fun marked(sent: Pair<String, List<Facet>>): List<String> {
        val bytes = sent.first.encodeToByteArray()
        return sent.second.map { facet ->
            val words = bytes.copyOfRange(facet.index.byteStart, facet.index.byteEnd).decodeToString()
            val what = facet.features.joinToString("+") { feature ->
                when (feature) {
                    is Facet.Feature.Link -> "link:${feature.uri}"
                    is Facet.Feature.Mention -> "mention:${feature.did}"
                    is Facet.Feature.Tag -> "tag:${feature.tag}"
                    is Facet.Feature.Format -> feature.kind.rawValue
                    is Facet.Feature.Time -> "time:${Times.stamp(feature.moment)}"
                    is Facet.Feature.Unknown -> feature.type
                }
            }
            "$words=$what"
        }
    }

    @Test
    fun linksAreFoundAsBlueskysComposerFindsThem() {
        val found = Written.links("see parfait.social, node.js and (https://a.test/x_(y)) or AUTOEXEC.BAT.")
        assertEquals(listOf(Facet.Feature.Link("https://parfait.social"), Facet.Feature.Link("https://a.test/x_(y)")), found.map { it.feature })
        assertEquals(listOf(Facet.Feature.Tag("art"), Facet.Feature.Tag("ok")), Written.tags("a #art, #123 and **#ok** x#no").map { it.feature })
    }

    @Test
    fun aPostIsSentWithItsLinksMentionsAndTags() = runTest {
        val sent = sent("🍨 hi @juliet.paris and @nobody.test, read [the docs](parfait.social/docs) #news.")
        assertEquals("🍨 hi @juliet.paris and @nobody.test, read the docs #news.", sent.first)
        assertEquals(listOf("@juliet.paris=mention:did:plc:j", "the docs=link:https://parfait.social/docs", "#news=tag:news"), marked(sent))
    }

    @Test
    fun formattingIsMarkedAndItsMarkersKept() = runTest {
        val sent = sent("so **very** _nice_ ~~bad~~ `x*y*z` but 2*3*4 and snake_case_name and \\*not\\*")
        assertEquals("so **very** _nice_ ~~bad~~ `x*y*z` but 2*3*4 and snake_case_name and *not*", sent.first)
        assertEquals(listOf("very=bold", "nice=italic", "bad=strikethrough", "x*y*z=code"), marked(sent))
    }

    @Test
    fun aLinkInsideBoldIsBothAndCodeHoldsNoLinks() = runTest {
        val sent = sent("**see parfait.social now** and `parfait.social`")
        assertEquals(listOf("see =bold", "parfait.social=link:https://parfait.social+bold", " now=bold", "parfait.social=code"), marked(sent))
    }

    @Test
    fun aSpoilerIsShiftedAsItsPosted() = runTest {
        val sent = sent("the end: ||Snape kills 42 at parfait.social||")
        assertEquals("the end: ||Fancr xvyyf 97 ng cnesnvg.fbpvny||", sent.first)
        assertEquals(listOf("Fancr xvyyf 97 ng cnesnvg.fbpvny=spoiler"), marked(sent))
        assertEquals(listOf("the end: ", "Snape kills 42 at parfait.social"), RichText.pieces(sent.first, sent.second).map { it.text })
    }

    @Test
    fun lengthIsCountedAsSentAndEmptyLinesFold() {
        assertEquals("the docs", Compose.posted("[the docs](https://parfait.social/a/very/long/address)"))
        assertEquals(292, Compose.remaining("[the docs](https://parfait.social/a/very/long/address)"))
        assertEquals("a\n\n b", Compose.tidied("  a\n\n\n\n b \n"))
        assertEquals("https://a.test/1", Compose.firstLink("x [d](a.test/1) then b.test"))
        assertNull(Compose.firstLink("no links, node.js"))
    }
}

@Suppress("unused")
private val epoch: Instant = Instant.EPOCH
