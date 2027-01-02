package social.parfait.kit

import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

class EditingTest {
    private fun apply(text: String, from: Int, to: Int, kind: Compose.FormatButton): Pair<String, String> {
        val change = Compose.format(text, Span(from, to), kind)
        val after = text.replaceRange(change.range.start, change.range.end, change.text)
        return after to after.substring(change.select.start, change.select.end)
    }

    @Test
    fun aButtonTurnsFormattingOnAndOff() {
        assertEquals("so **very** nice" to "very", apply("so very nice", 2, 8, Compose.FormatButton.BOLD))
        assertEquals("so very nice" to "very", apply("so **very** nice", 5, 9, Compose.FormatButton.BOLD))
        assertEquals("so very nice" to "very", apply("so **very** nice", 3, 11, Compose.FormatButton.BOLD))
        assertEquals("***very***" to "very", apply("**very**", 2, 6, Compose.FormatButton.ITALIC))
        assertEquals("**very**" to "very", apply("***very***", 3, 7, Compose.FormatButton.ITALIC))
        assertEquals("a ||||" to "", apply("a ", 2, 2, Compose.FormatButton.SPOILER))
        val link = Compose.format("see docs", Span(4, 8), Compose.FormatButton.LINK)
        assertTrue(link.text == "[docs]()" && link.select == Span(11, 11))
    }

    /** A button pressed with nothing selected, the caret where the ^ is; and where it is after. */
    private fun pressed(text: String, kind: Compose.FormatButton): String {
        val caret = text.indexOf('^')
        val (after, _) = apply(text.replace("^", ""), caret, caret, kind)
        val change = Compose.format(text.replace("^", ""), Span(caret, caret), kind)
        assertEquals(change.select.start, change.select.end)
        return StringBuilder(after).insert(change.select.start, '^').toString()
    }

    @Test
    fun aButtonStepsOutOfWhatsBeenTypedAndBackIn() {
        assertEquals("so **^**", pressed("so ^", Compose.FormatButton.BOLD))
        assertEquals("so ^", pressed("so **^**", Compose.FormatButton.BOLD))
        assertEquals("so **very**^", pressed("so **very^**", Compose.FormatButton.BOLD))
        assertEquals("so **very^**", pressed("so **very**^", Compose.FormatButton.BOLD))
        assertEquals("*a*^ b", pressed("*a^* b", Compose.FormatButton.ITALIC))
        assertEquals("~~a~~^", pressed("~~a^~~", Compose.FormatButton.STRIKETHROUGH))
        assertEquals("`a`^", pressed("`a^`", Compose.FormatButton.CODE))
        assertEquals("||a||^", pressed("||a^||", Compose.FormatButton.SPOILER))
        // A space typed first goes outside, as markers hug their words.
        assertEquals("so **very** ^", pressed("so **very ^**", Compose.FormatButton.BOLD))
        // One inside another: out of the one pressed, and of any inside it.
        assertEquals("***a*^**", pressed("***a^***", Compose.FormatButton.ITALIC))
        assertEquals("***a***^", pressed("***a^***", Compose.FormatButton.BOLD))
        assertEquals("***a^***", pressed("***a***^", Compose.FormatButton.ITALIC))
        // Another kind starts, as it did.
        assertEquals("**a ~~^~~**", pressed("**a ^**", Compose.FormatButton.STRIKETHROUGH))
        assertEquals("**a** **^**", pressed("**a** ^", Compose.FormatButton.BOLD))
    }

    @Test
    fun theMentionBeingTypedIsFound() {
        assertEquals("jul" to 3, Compose.mentionBeingTyped("hi @jul", 7))
        assertEquals("", Compose.mentionBeingTyped("hi @", 4)?.first)
        assertNull(Compose.mentionBeingTyped("mail a@b", 8))
        assertEquals("Zoë" to 3, Compose.mentionBeingTyped("hi @Zoë", 7))
        assertEquals("日本", Compose.mentionBeingTyped("@日本", 3)?.first)
        assertNull(Compose.mentionBeingTyped("hi @jul ", 8))
    }

    @Test
    fun whatsWrittenIsMarkedForShowing() {
        val text = "a **b** #c `d`"
        val marks = Compose.marks(text).map { (span, mark) -> "${text.substring(span.start, span.end)}=${mark.name.lowercase()}" }
        assertEquals(setOf("#c=linked", "**=faint", "b=bold", "`=faint", "d=code"), marks.toSet())
    }
}

class PictureOrderTest {
    @Test
    fun oneHeldGoesToThePlaceItsMiddleIsNearest() {
        // Two others, 100 and 200 wide, 10 apart: places for one 50 wide start at 0, 110 and 320.
        fun place(left: Float) = RowOrder.place(listOf(100f, 200f), 50f, 10f, left + 25f)
        assertEquals(listOf(0, 0, 1, 1, 2, 2), listOf(-80f, 50f, 60f, 210f, 220f, 900f).map(::place))
        assertEquals(0, RowOrder.place(emptyList(), 50f, 10f, 400f))
    }

    @Test
    fun aDraftsPicturesArePutInAnotherOrderAllOfEachKept() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        for (id in listOf("a", "b", "c")) list.attach(Draft.Attached(id, "what $id shows", 10, 10, "image/jpeg"), "d")
        list.reorder(listOf("c", "a", "b"), "d")
        assertEquals(listOf("c" to "what c shows", "a" to "what a shows", "b" to "what b shows"), list["d"]?.images?.map { it.id to it.alt })
        // One added since it was picked up goes last; one taken out is no matter.
        list.attach(Draft.Attached("e", "", 10, 10, "image/jpeg"), "d")
        list.reorder(listOf("b", "gone", "c", "a"), "d")
        assertEquals(listOf("b", "c", "a", "e"), list["d"]?.images?.map { it.id })
    }
}

class LinkCardDraftTest {
    private val page = Draft.Linked("https://a.test/x", LinkCard.address("https://a.test/x"))

    private fun draft(text: String, link: Draft.Linked?) = DraftList().apply {
        start("d", "did:plc:me")
        write(text, "d")
        update("d") { it.copy(link = link) }
    }

    @Test
    fun aCardStaysWithItsLinkTakenOutOfTheWords() {
        val list = draft("look https://a.test/x", page)
        assertNull(list["d"]?.keptLink)
        list.write("look", "d")
        assertEquals("https://a.test/x", list["d"]?.keptLink)
        // Alone, it's enough to keep, and to send.
        list.write("", "d")
        assertTrue(list.worthKeeping("d") && list.canSend("d"))
        // Still there with the app closed and opened again.
        val kept = ParfaitJson.decodeFromString(DraftList.serializer(), ParfaitJson.encodeToString(DraftList.serializer(), list))
        assertEquals(page, kept["d"]?.link)
        list.update("d") { it.copy(link = null) }
        assertFalse(list.worthKeeping("d"))
    }

    @Test
    fun oneBackspaceAtALinksEndIsToldFromOthers() {
        fun after(was: String, caret: Int): String? {
            val now = was.removeRange(caret - 1, caret)
            return Compose.linkErased(was, now, caret)?.let { now.removeRange(it.start, it.end) }
        }
        assertEquals("look ", after("look https://a.test/x", 21))
        assertEquals("", after("https://a.test/x", 16))
        assertEquals("a b", after("a https://a.test/x b", 18))
        assertEquals("(", after("(https://a.test/x", 17))
        // Further in, after it, or with more than a letter gone.
        assertNull(after("look https://a.test/x", 20))
        assertNull(after("look https://a.test/x ", 22))
        assertNull(Compose.linkErased("look https://a.test/x", "look https://a.test", 21))
        assertNull(Compose.linkErased("look", "look", 0))
    }

    @Test
    fun whatGoesOutChangesWithAKeptLinkNotWithItsCardRead() {
        fun holding(text: String, link: Draft.Linked?) = draft(text, link)["d"]?.copy(updatedAt = Instant.EPOCH)?.holding
        assertEquals(holding("look https://a.test/x", null), holding("look https://a.test/x", page))
        assertTrue(holding("look", page) != holding("look", null))
        assertEquals(holding("look", Draft.Linked(page.uri)), holding("look", page))
    }

    @Test
    fun splitALinksCardGoesWithItsLink() {
        val long = "A sentence here. ".repeat(25)
        // Its link goes to a later post, which makes the card.
        val list = draft(long + "https://a.test/x", page)
        assertTrue(list.split("d") && list["d"]?.link == null)
        // Left in the first, or taken out before, it's the first's.
        val first = draft("https://a.test/x $long", page)
        assertTrue(first.split("d") && first["d"]?.link == page)
        val out = draft(long, page)
        assertTrue(out.split("d") && out["d"]?.link == page)
    }

    private val post = Draft.LinkedPost("https://bsky.app/profile/a.test/post/3abc", RecordRef("at://did:plc:a/app.bsky.feed.post/3abc", "c"))

    @Test
    fun aPageAndAPostAreEachFoundWhereverTheyAre() {
        for (text in listOf("${post.uri} and ${page.uri}", "${page.uri} and ${post.uri}", "[one](${post.uri}) [two](${page.uri})")) {
            assertEquals(page.uri to post.uri, Compose.firstLink(text, LinkKind.PAGE) to Compose.firstLink(text, LinkKind.POST), text)
        }
        assertNull(Compose.firstLink(post.uri, LinkKind.PAGE))
        assertNull(Compose.firstLink(page.uri, LinkKind.POST))
        // A profile's link, or a feed's, is a page's.
        assertEquals(LinkKind.PAGE, LinkKind.of("https://bsky.app/profile/a.test"))
    }

    @Test
    fun aQuoteStaysAsItsLinkGoesAndAPagesComes() {
        val list = draft(post.uri, null)
        list.update("d") { it.copy(linkedPost = post) }
        assertNull(list["d"]?.keptPost)
        list.write("", "d")
        assertTrue(list["d"]?.keptPost == post && list.canSend("d") && list.worthKeeping("d"))
        val alone = list["d"]?.holding
        list.write(page.uri, "d")
        list.update("d") { it.copy(link = page) }
        assertTrue(list["d"]?.keptPost == post && list["d"]?.keptLink == null)
        list.write("", "d")
        assertTrue(list["d"]?.keptPost == post && list["d"]?.keptLink == page.uri)
        assertTrue(list["d"]?.holding != alone)
        // One taken off, the other's still enough to send.
        list.update("d") { it.unlinked(LinkKind.PAGE) }
        assertTrue(list.canSend("d") && list["d"]?.holding == alone)
        list.update("d") { it.unlinked(LinkKind.POST) }
        assertFalse(list.canSend("d"))
    }

    @Test
    fun aDraftFromWhenItHadOneLinkOpensAsItWas() {
        fun opened(fields: String) =
            ParfaitJson.decodeFromString(Draft.serializer(), """{ "id": "d", "account": "did:plc:me", "updatedAt": "2026-11-28T10:00:00Z", $fields }""")
        val quoting = opened(""""text": "look", "noCard": false, "link": { "uri": "${post.uri}" }""")
        assertTrue(quoting.linkedPost == Draft.LinkedPost(post.uri) && quoting.link == null)
        val carded = opened(""""text": "look", "link": { "uri": "${page.uri}" }""")
        assertTrue(carded.link?.uri == page.uri && carded.linkedPost == null)
        // Taken off, it's still off: whichever it was.
        val unquoted = opened(""""text": "${post.uri}", "noCard": true""")
        assertTrue(unquoted.noLinkQuote && !unquoted.noCard)
        val uncarded = opened(""""text": "${page.uri}", "noCard": true""")
        assertTrue(uncarded.noCard && !uncarded.noLinkQuote)
        // And read again once it's been kept as they are now; a card alone taken off, beside a post's link first, among them.
        val now = uncarded.copy(text = "${post.uri} ${page.uri}", linkedPost = post)
        for (each in listOf(quoting, carded, unquoted, uncarded, now)) {
            assertEquals(each, ParfaitJson.decodeFromString(Draft.serializer(), ParfaitJson.encodeToString(Draft.serializer(), each)))
        }
    }

    @Test
    fun whatWasBeingSentBeforeIsStillToldAsTheSame() {
        val draft = draft("look", page)["d"]!!
        // As it was written down then, with nothing said of a quote taken off.
        assertFalse("noLinkQuote" in draft.holding || "linkedPost" in draft.holding)
        val whole = ParfaitJson.encodeToString(Draft.serializer(), draft.copy(updatedAt = Instant.EPOCH, link = Draft.Linked(page.uri)))
        assertEquals(whole.replace("\"noLinkQuote\":false,", ""), draft.holding)
        assertTrue("noLinkQuote" in draft.copy(noLinkQuote = true).holding)
    }

    @Test
    fun splitAQuoteGoesWithItsOwnLink() {
        val list = draft("${page.uri} " + "A sentence here. ".repeat(25) + post.uri, page)
        list.update("d") { it.copy(linkedPost = post) }
        assertTrue(list.split("d") && list["d"]?.link == page && list["d"]?.linkedPost == null)
    }
}

class ThreadDraftTest {
    @Test
    fun aThreadIsItsFirstPostAndThoseAfter() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        list.write("one", "d")
        assertEquals("d~b", list.addPost("d", partId = "b"))
        val third = list.addPost("d", partId = "c")!!
        list.write("three", third)
        val early = list.addPost("d", after = "d", text = "early", partId = "a")!!
        assertEquals(listOf("d", early, "d~b", third), list.parts("d").map { it.id })
        assertEquals(listOf("one", "early", "three"), list.outgoing("d").map { it.text })
        assertTrue(list.canSend("d"))
        assertEquals(listOf("d"), list.listed("did:plc:me").map { it.id })
        list.removePost(early)
        assertEquals(listOf("d~b", third), list["d"]?.more)
        list.discard("d")
        assertNull(list[third])
    }

    @Test
    fun whatHasNoDescriptionIsFoundPostByPost() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        list.write("one", "d")
        val second = list.addPost("d", partId = "b")!!
        assertNull(list.lackingAlt("d"))
        // Pictures, in order; spaces are no description.
        list.attach(Draft.Attached("p1", "A cat", 1, 1, "image/jpeg"), "d")
        list.attach(Draft.Attached("p2", " \n", 1, 1, "image/jpeg"), "d")
        list.attach(Draft.Attached("p3", "", 1, 1, "image/jpeg"), "d")
        assertEquals("p2", list.lackingAlt("d")?.undescribedPicture?.id)
        list.describe("p2", "d", "A dog")
        assertEquals("p3", list.lackingAlt("d")?.undescribedPicture?.id)
        list.describe("p3", "d", "A bird")
        assertNull(list.lackingAlt("d"))
        // Then the next post's: a GIF, whose service's own words don't count, or a video.
        list.update(second) { it.copy(gif = Draft.Gif("https://a.test/g.gif", "wave", "", 1, 1, "https://a.test/g.jpg")) }
        assertEquals(second, list.lackingAlt("d")?.id)
        list.update(second) { it.copy(gif = it.gif?.copy(alt = "Someone waving")) }
        assertNull(list.lackingAlt("d"))
        list.update(second) { it.copy(gif = null, video = Draft.Video("v", "", 1, 1, "video/mp4")) }
        assertTrue(list.lackingAlt("d")?.let { it.id == second && it.undescribedPicture == null } == true)
        list.update(second) { it.copy(video = it.video?.copy(alt = "Waves")) }
        assertNull(list.lackingAlt("d"))
    }

    @Test
    fun aDraftCarriedToAnotherAccountGoesWholeAndIsSyncedAfresh() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        list.write("one", "d")
        val second = list.addPost("d", partId = "b")!!
        list.write("two", second)
        list.update("d") { it.copy(remoteId = "remote", syncedAs = "sent") }
        list.carry("d", "did:plc:other")
        assertTrue(list.parts("d").all { it.account == "did:plc:other" && it.remoteId == null && it.syncedAs == null })
        assertEquals(listOf("d"), list.listed("did:plc:other").map { it.id })
        assertTrue(list.listed("did:plc:me").isEmpty())
    }

    @Test
    fun aThreadIsKeptForWhatAnyPostHolds() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        val second = list.addPost("d", partId = "b")!!
        assertFalse(list.worthKeeping("d"))
        list.write("later words", second)
        assertTrue(list.worthKeeping("d"))
        assertFalse(list.canSend("d"))
        list.write("first", "d")
        list.write("x".repeat(301), second)
        assertFalse(list.canSend("d"))
        // Made to fit.
        list.update(second) { it.copy(text = "short enough") }
        assertTrue(list.canSend("d"))
    }

    @Test
    fun pruningTakesEmptyPostsOutOfThreadsLeft() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        list.write("kept", "d")
        val empty = list.addPost("d", partId = "b")!!
        list.start("e", "did:plc:me")
        list.addPost("e", partId = "x")
        list.prune(setOf("d"))
        assertNotNull(list[empty])
        assertTrue(list["e"] == null && list["e~x"] == null)
        list.prune()
        assertNull(list[empty])
        assertEquals(true, list["d"]?.more?.isEmpty())
    }

    @Test
    fun aLongPostSplitsWhereItReads() {
        val sentence = "This is a sentence of some length that says a thing. "
        val long = sentence.repeat(12).trim()
        val posts = Compose.splitIntoPosts(long)
        assertTrue(posts.size > 1)
        assertTrue(posts.all { Compose.remaining(it) >= 0 })
        assertTrue(posts.dropLast(1).all { it.endsWith(".") })
        assertEquals(long, posts.joinToString(" "))
        val paragraphs = "word ".repeat(40) + "end.\n\n" + "more ".repeat(40)
        assertEquals(true, Compose.splitIntoPosts(paragraphs).firstOrNull()?.endsWith("end."))
        assertEquals(listOf(300, 300, 100), Compose.splitIntoPosts("a".repeat(700)).map { it.length })
        assertEquals(listOf("short"), Compose.splitIntoPosts("short"))
    }

    @Test
    fun splittingADraftPutsTheRestRightAfter() {
        val list = DraftList()
        list.start("d", "did:plc:me")
        val tail = list.addPost("d", text = "tail", partId = "z")!!
        list.write("A sentence here. ".repeat(30), "d")
        assertTrue(list.split("d"))
        val parts = list.parts("d")
        assertTrue(parts.size > 2)
        assertEquals(tail, parts.last().id)
        assertTrue(parts.all { Compose.remaining(it.text) >= 0 })
        assertFalse(list.split("d"))
    }
}

class DraftSyncTest {
    private val me = "did:plc:me"
    private val device = "phone"

    private fun view(id: String, texts: List<String>, seconds: Long, media: Boolean = false): DraftSync.View {
        val posts = texts.mapIndexed { index, text ->
            if (index == 0 && media) """{ "text": "$text", "embedImages": [ { "localRef": { "path": "web/x/1" } } ] }""" else """{ "text": "$text" }"""
        }
        return DraftSync.View.read(
            ParfaitJson.parseToJsonElement(
                """{ "id": "$id", "createdAt": "2026-11-28T10:00:00Z", "updatedAt": "${Instant.ofEpochSecond(seconds)}",
                  "draft": { "posts": [${posts.joinToString(",")}], "postgateEmbeddingRules": [ { "${'$'}type": "app.bsky.feed.postgate#disableRule" } ] } }"""
            ) as JsonObject
        )
    }

    @Test
    fun aDraftWrittenElsewhereArrivesWithItsThreadAndSaysWhereItsPicturesAre() {
        val list = DraftList()
        val outcome = list.merge(listOf(view("r1", listOf("first", "second"), 1_000, media = true)), me, emptySet(), device, newId = { "new" })
        val made = list.parts("new")
        assertEquals(listOf("first", "second"), made.map { it.text })
        assertTrue(made[0].remoteId == "r1" && made[0].elsewhere != null && made[0].interaction?.quotes == false)
        assertFalse(list.changedHere("new", device))
        assertTrue(outcome.push.isEmpty())
    }

    @Test
    fun aLinksCardKeptWithoutItsLinkGoesThereAndComesBack() {
        fun arriving(id: String, text: String, uri: String, seconds: Long) = DraftSync.View.read(
            ParfaitJson.parseToJsonElement(
                """{ "id": "$id", "createdAt": "2026-11-28T10:00:00Z", "updatedAt": "${Instant.ofEpochSecond(seconds)}",
                  "draft": { "posts": [ { "text": "$text", "embedExternals": [ { "uri": "$uri" } ] } ] } }"""
            ) as JsonObject
        )
        val list = DraftList()
        list.start("d", me)
        list.write("look https://a.test/x", "d")
        list.update("d") { it.copy(link = Draft.Linked("https://a.test/x")) }
        // In the words, it's found there.
        assertFalse("embedExternals" in DraftSync.fingerprint(DraftSync.remote("d", list, device))!!)
        list.write("look", "d")
        assertTrue("embedExternals" in DraftSync.fingerprint(DraftSync.remote("d", list, device))!!)

        // One from Bluesky's app: a link, not pictures left on another device.
        list.merge(listOf(arriving("r1", "see", "https://a.test/y", 1_000)), me, emptySet(), device, newId = { "new" })
        assertEquals("https://a.test/y", list["new"]?.link?.uri)
        assertNull(list["new"]?.elsewhere)
        assertFalse(list.changedHere("new", device))
        // Its card, once read, stays through a change of its words there.
        val card = Draft.Linked("https://a.test/y", LinkCard.address("https://a.test/y"))
        list.update("new") { it.copy(link = card) }
        assertFalse(list.changedHere("new", device))
        list.merge(listOf(arriving("r1", "see this", "https://a.test/y", 2_000)), me, emptySet(), device)
        assertTrue(list["new"]?.text == "see this" && list["new"]?.link == card)
        // A GIF, kept there the same way, is still one.
        val gif = "https://static.klipy.com/a/b.gif?hh=100&ww=200"
        list.merge(listOf(arriving("r2", "", gif, 1_000)), me, emptySet(), device, newId = { "gif" })
        assertTrue(list["gif"]?.link == null && list["gif"]?.elsewhere != null)
    }

    @Test
    fun aCardAndAQuoteKeptWithoutTheirLinksBothGoThereAndComeBack() {
        val page = "https://a.test/x"
        val post = Draft.LinkedPost("https://bsky.app/profile/a.test/post/3abc", RecordRef("at://did:plc:a/app.bsky.feed.post/3abc", "c"))
        fun there(list: DraftList) = DraftSync.View.read(json("id" to "r", "updatedAt" to "2026-11-28T10:00:00Z", "draft" to DraftSync.remote("d", list, device)))
        val list = DraftList()
        list.start("d", me)
        list.update("d") { it.copy(linkedPost = post) }
        // Alone, a quoted post's link goes as Bluesky's app keeps it.
        assertTrue(there(list).draft.posts[0].let { it.link == post.uri && it.quote == null })
        list.update("d") { it.copy(link = Draft.Linked(page)) }
        val later = list.addPost("d", text = "later")!!
        list.update(later) { it.copy(link = Draft.Linked(page), linkedPost = post) }
        val both = there(list)
        assertTrue(both.draft.posts.all { it.link == page && it.quote == post.ref })
        // Beside a GIF, which is kept as a link is, the card isn't, and the quote goes the same.
        val gif = Draft.Gif("https://static.klipy.com/a/b.gif?hh=100&ww=200", "a gif", width = 200, height = 100, still = "")
        list.update("d") { it.copy(gif = gif) }
        assertTrue(there(list).draft.posts[0].let { it.link == null && it.quote == post.ref })

        val other = DraftList()
        other.merge(listOf(both), me, emptySet(), device, newId = { "new" })
        val parts = other.parts("new")
        assertTrue(parts[0].link?.uri == page && parts[0].quote?.ref == post.ref && parts[0].linkedPost == null)
        assertTrue(parts[1].link?.uri == page && parts[1].keptPost?.ref == post.ref)
        assertFalse(other.changedHere("new", device))
    }

    @Test
    fun aCardKeptBesidePicturesIsntSaidThereButIsStillHereForWhenTheyGo() {
        val page = Draft.Linked("https://a.test/x", LinkCard.address("https://a.test/x"))
        val post = Draft.LinkedPost("https://bsky.app/profile/a.test/post/3abc", RecordRef("at://did:plc:a/app.bsky.feed.post/3abc", "c"))
        fun there(list: DraftList, text: String, updated: String) = DraftSync.View.read(
            json("id" to "r", "updatedAt" to updated, "draft" to JsonObject(DraftSync.remote("d", list, device)!!.let { body ->
                body + ("posts" to JsonArray(body.arr("posts")!!.map { JsonObject(it as JsonObject + ("text" to JsonPrimitive(text))) }))
            })),
        )
        val list = DraftList()
        list.start("d", me)
        list.write("look", "d")
        list.update("d") { it.copy(link = page, linkedPost = post, images = listOf(Draft.Attached("p", "", 10, 10, "image/jpeg"))) }
        // The place for a link is the quote's, then.
        val view = there(list, "look", "2026-11-28T10:00:00Z")
        assertTrue(view.draft.posts[0].let { it.link == post.uri && it.quote == null })
        // Its words changed there, it's still remembered here.
        list.settle("d", "r", view.updatedAt, device)
        list.merge(listOf(there(list, "look here", "2026-11-28T11:00:00Z")), me, emptySet(), device)
        assertTrue(list["d"]?.text == "look here" && list["d"]?.link == page && list["d"]?.linkedPost == post)
        // With the picture taken out, both are said again.
        list.update("d") { it.copy(images = emptyList()) }
        assertTrue(there(list, "look", "2026-11-28T12:00:00Z").draft.posts[0].let { it.link == page.uri && it.quote == post.ref })
    }

    @Test
    fun aChangeThereIsTakenUnlessItsChangedHereToo() {
        val list = DraftList()
        list.merge(listOf(view("r1", listOf("v1"), 1_000)), me, emptySet(), device, newId = { "d" })
        list.merge(listOf(view("r1", listOf("v2"), 2_000)), me, emptySet(), device)
        assertEquals("v2", list["d"]?.text)
        list.write("mine", "d")
        assertTrue(list.merge(listOf(view("r1", listOf("v3"), 3_000)), me, emptySet(), device).push.isEmpty())
        assertEquals("mine", list["d"]?.text)
    }

    @Test
    fun aChangeHereThatNeverGotThereIsSentAgain() {
        val list = DraftList()
        val there = listOf(view("r1", listOf("v1"), 1_000))
        list.merge(there, me, emptySet(), device, newId = { "d" })
        assertTrue(list.merge(there, me, emptySet(), device).push.isEmpty())
        // Written with no network, say: Bluesky still has it as it was.
        list.write("v1, and more", "d")
        assertEquals(listOf("d"), list.merge(there, me, emptySet(), device).push)
        assertEquals("v1, and more", list["d"]?.text)
    }

    @Test
    fun aDraftThatGotThereWhileItWasAskedIsntGone() {
        val list = DraftList()
        list.start("d", me)
        list.write("just saved", "d")
        list.settle("d", "r1", Instant.now() - DraftSync.LAG, device)
        // Asked before it was there, the list comes back without it.
        list.merge(emptyList(), me, emptySet(), device, before = emptySet())
        assertEquals("just saved", list["d"]?.text)
        // There when asked, and no longer listed: sent or thrown away elsewhere.
        list.merge(emptyList(), me, emptySet(), device, before = setOf("r1"))
        assertNull(list["d"])
    }

    @Test
    fun aDraftOnlyJustKeptThereIsntTakenForThrownAwayWhileTheListCatchesUp() {
        val list = DraftList()
        list.start("d", me)
        list.write("words", "d")
        list.settle("d", "r1", Instant.now(), device)
        assertTrue(list.merge(emptyList(), me, emptySet(), device, before = setOf("r1")).dropped.isEmpty())
        assertEquals("words", list["d"]?.text)
        list.settle("d", "r1", Instant.now() - DraftSync.LAG, device)
        assertEquals(listOf("d"), list.merge(emptyList(), me, emptySet(), device, before = setOf("r1")).dropped.map { it.id })
    }

    @Test
    fun aDraftWhosePicturesAreElsewhereGoesByItsWordsAlone() {
        val list = DraftList()
        list.merge(listOf(view("r1", listOf("", "second"), 1_000, media = true)), me, emptySet(), device, newId = { "d" })
        // Kept, but nothing in its first post to send from here.
        assertTrue(list.worthKeeping("d") && list["d"]!!.leavesPictures && !list.canSend("d"))
        list.write("words", "d")
        assertTrue(list.canSend("d"))
    }

    @Test
    fun aDraftPutBackIsntTakenForSentElsewhere() {
        val list = DraftList()
        list.start("d", me)
        list.write("words", "d")
        list.settle("d", "r1", Instant.now(), device)
        val thrown = list.parts("d")
        list.discard("d")
        thrown.forEach(list::restore)
        val outcome = list.merge(emptyList(), me, emptySet(), device)
        assertTrue(list["d"]?.text == "words" && outcome.push == listOf("d"))
    }

    @Test
    fun aDraftsContentWarningsGoThereAndComeBack() {
        val list = DraftList()
        list.start("d", me)
        list.write("words", "d")
        list.update("d") { it.copy(labels = listOf("nudity")) }
        val there = DraftSync.Body.read(assertNotNull(DraftSync.remote("d", list, device)))
        assertEquals(listOf("nudity"), there.posts[0].labels)
        // One that says nothing of any leaves those here.
        list.settle("d", "r1", Instant.ofEpochSecond(1_000), device)
        list.merge(listOf(view("r1", listOf("changed"), 2_000)), me, emptySet(), device)
        assertTrue(list["d"]?.text == "changed" && list["d"]?.labels == listOf("nudity"))
    }

    @Test
    fun goneThereGoesHereAndOnesNotThereYetAreToBeSent() {
        val list = DraftList()
        list.merge(listOf(view("r1", listOf("kept"), 1_000)), me, emptySet(), device, newId = { "d" })
        list.start("local", me)
        list.write("written here", "local")
        val outcome = list.merge(listOf(view("r2", listOf("taken off"), 1_000)), me, setOf("r2"), device)
        assertNull(list["d"])
        assertTrue(outcome.push == listOf("local") && outcome.delete == listOf("r2") && outcome.dropped.map { it.id } == listOf("d"))
    }

    @Test
    fun aDraftIsKeptOnBlueskyAsTheWebKeepsIt() {
        val list = DraftList()
        list.start("d", me)
        list.write("hello", "d")
        list.update("d") { it.copy(interaction = PostInteraction(listOf(PostInteraction.ReplyRule.Following), quotes = true), langs = listOf("en")) }
        val remote = assertNotNull(DraftSync.remote("d", list, device))
        assertEquals("hello", remote.arr("posts")!!.objects.first().str("text"))
        assertEquals("app.bsky.feed.threadgate#followingRule", remote.arr("threadgateAllow")!!.objects.first().str("\$type"))
        assertTrue(remote["postgateEmbeddingRules"] == null && remote.str("deviceName") == "parfait")
        list.start(Draft.replyId("at://x"), me, reply = ReplyRefs(RecordRef("a", "c"), RecordRef("a", "c")))
        assertNull(DraftSync.remote(Draft.replyId("at://x"), list, device))
    }

    @Test
    fun aPageCameBackAgainIsntTakenForMoreDrafts() = runTest {
        var asked = 0
        val server = Recorder {
            asked += 1
            200 to """{ "cursor": "c$asked", "drafts": [ { "id": "d1", "createdAt": "2026-11-28T10:00:00Z", "updatedAt": "2026-11-28T10:00:00Z", "draft": { "posts": [ { "text": "hi" } ] } } ] }"""
        }
        assertEquals(listOf("d1"), XrpcClient(server).remoteDrafts().map { it.id })
        assertEquals(2, asked)
        // A page that isn't full, with all those known in it: the last. One of them missing, it's asked on.
        asked = 0
        XrpcClient(server).remoteDrafts(known = setOf("d1"))
        assertEquals(1, asked)
        asked = 0
        XrpcClient(server).remoteDrafts(known = setOf("d1", "d2"))
        assertEquals(2, asked)
    }
}

class RecordCidTest {
    /** Records and their versions as the web app works them out (@atcute/cbor, @atcute/cid). */
    private val fromTheWeb = listOf(
        """{"${'$'}type": "app.bsky.feed.post", "text": "hello", "createdAt": "2026-12-01T15:00:00.000Z"}""" to
            "bafyreigskwe6mv4dp2buknvucji3772uu5inho3u2nwjim3hh44axwqcii",
        """{"${'$'}type": "app.bsky.feed.post", "text": "héllo 🧁 wörld — “quotes” 👩‍👩‍👧", "langs": ["fr", "en"], "createdAt": "2026-12-01T15:00:00.123Z"}""" to
            "bafyreichrvbmn52oilv7lwlwxjjwzai4s72t2ub62yd7vot4bda7a73qg4",
        """{"${'$'}type": "app.bsky.feed.post", "text": "see example.com and @pds.ls #tag", "facets": [{"index": {"byteStart": 4, "byteEnd": 15}, "features": [{"${'$'}type": "app.bsky.richtext.facet#link", "uri": "https://example.com"}]}, {"index": {"byteStart": 20, "byteEnd": 27}, "features": [{"${'$'}type": "app.bsky.richtext.facet#mention", "did": "did:plc:abc123"}]}, {"index": {"byteStart": 28, "byteEnd": 32}, "features": [{"${'$'}type": "app.bsky.richtext.facet#tag", "tag": "tag"}]}], "createdAt": "2026-12-01T15:00:00.000Z"}""" to
            "bafyreidaylwifeb2jlgnwpilul2l4p4acz26ktqhnaz6lv6sily7naydzm",
        """{"${'$'}type": "app.bsky.feed.post", "text": "reply", "reply": {"root": {"uri": "at://did:plc:a/app.bsky.feed.post/3abc", "cid": "bafyreie5737gdxlw5i64vzichcalba3z2v5n6icifvx5xytvske7mr3hpm"}, "parent": {"uri": "at://did:plc:a/app.bsky.feed.post/3abd", "cid": "bafyreie5737gdxlw5i64vzichcalba3z2v5n6icifvx5xytvske7mr3hpm"}}, "createdAt": "2026-12-01T15:00:00.000Z"}""" to
            "bafyreigjgvadwohi2kv2eazcdu773ktl5pgwfxamykmeafzo3vvohuhfru",
        """{"${'$'}type": "app.bsky.feed.post", "text": "", "embed": {"${'$'}type": "app.bsky.embed.images", "images": [{"alt": "a cat", "image": {"${'$'}type": "blob", "ref": {"${'$'}link": "bafkreigh2akiscaildcqabsyg3dfr6chu3fgpregiymsck7e7aqa4s52zy"}, "mimeType": "image/jpeg", "size": 123456}, "aspectRatio": {"width": 4000, "height": 3000}}]}, "labels": {"${'$'}type": "com.atproto.label.defs#selfLabels", "values": [{"val": "nudity"}]}, "createdAt": "2026-12-01T15:00:00.000Z"}""" to
            "bafyreibiqda3dvsnfqoz3zdfyslpq2zjqdanrv4loihmuhzvmx2awf5z6m",
        """{"a": 1, "bb": -1, "ccc": -1000, "dd": true, "e": false, "f": null, "zz": 70000, "y": 4294967296, "é": "x", "long-key": [1, 2, [3]], "${'$'}bytes-not": "x"}""" to
            "bafyreiekob4qaonwkiy7xutb57zt5tufyjwf6rsmycxyajqtnav4mq3nmy",
    )

    @Test
    fun aRecordsVersionIsTheWebsOwn() {
        for ((json, cid) in fromTheWeb) assertEquals(cid, RecordCid.of(ParfaitJson.parseToJsonElement(json)), json)
    }

    @Test
    fun base32GoesBothWays() {
        val bytes = ByteArray(41) { it.toByte() }
        assertTrue(bytes.contentEquals(Base32.decode(Base32.encode(bytes))))
    }
}

class ThreadInOneWriteTest {
    /** Takes one write, as Bluesky does: each record kept, its version worked out from it. */
    private class Repo {
        val writes = mutableListOf<JsonObject>()
        val asked = mutableListOf<String>()
        val transport = XrpcTransport { request ->
            asked += request.nsid
            val input = ParfaitJson.parseToJsonElement(request.body!!.decodeToString()) as JsonObject
            val results = input.arr("writes")!!.objects.map { write ->
                writes += write
                json("uri" to "at://did:plc:me/${write.need("collection")}/${write.need("rkey")}", "cid" to RecordCid.of(write.needObject("value")))
            }
            HttpAnswer(200, okhttp3.Headers.headersOf(), json("results" to results).toString().encodeToByteArray())
        }
    }

    private fun reply(write: JsonObject): Triple<String?, String?, String?> {
        val reply = write.needObject("value").obj("reply") ?: return Triple(null, null, null)
        return Triple(reply.needObject("root").str("uri"), reply.needObject("parent").str("uri"), reply.needObject("parent").str("cid"))
    }

    @Test
    fun eachPostAnswersTheOneBeforeByItsVersionAsStored() = runTest {
        val repo = Repo()
        val answered = RecordRef("at://did:plc:a/app.bsky.feed.post/3aaa", "bafyreie5737gdxlw5i64vzichcalba3z2v5n6icifvx5xytvske7mr3hpm")
        val guest = XrpcClient(Recorder { 400 to "{}" })
        val made = XrpcClient(repo.transport).postThread(
            listOf(
                ThreadPart("one 🧁", interaction = PostInteraction(emptyList(), quotes = false), langs = listOf("en")),
                ThreadPart("two, see example.com", langs = listOf("en")),
                ThreadPart("three", langs = listOf("en")),
            ),
            ReplyRefs(answered, answered), "did:plc:me", guest,
        )
        assertEquals(listOf("com.atproto.repo.applyWrites"), repo.asked)
        val posts = repo.writes.filter { it.str("collection") == "app.bsky.feed.post" }
        assertTrue(posts.size == 3 && made.size == 3)
        assertEquals(5, repo.writes.size)
        assertEquals(answered.uri, reply(posts[0]).second)
        for (index in 1 until 3) {
            assertEquals(answered.uri, reply(posts[index]).first)
            assertEquals(made[index - 1].uri, reply(posts[index]).second)
            assertEquals(made[index - 1].cid, reply(posts[index]).third)
        }
    }

    @Test
    fun aNewThreadIsRootedAtItsFirstPost() = runTest {
        val repo = Repo()
        val made = XrpcClient(repo.transport).postThread(listOf(ThreadPart("start"), ThreadPart("more")), did = "did:plc:me", resolver = XrpcClient(Recorder { 400 to "{}" }))
        val root = repo.writes.last().needObject("value").needObject("reply").needObject("root")
        assertEquals(made[0].uri, root.str("uri"))
        assertEquals(made[0].cid, root.str("cid"))
    }
}

class LostAnswerTest {
    /** Keeps the posts it's sent, by key, and gives one back when it's asked for. */
    private class Repo {
        val kept = mutableSetOf<String>()

        /** Whether the next answer's lost on its way back, what was asked done all the same. */
        var losing = false
        var written = 0
        val transport = XrpcTransport { request ->
            val (status, answer) = if (request.nsid == "com.atproto.repo.getRecord") {
                val key = request.query.first { it.first == "rkey" }.second
                if (key in kept) 200 to json("uri" to "at://did:plc:me/app.bsky.feed.post/$key", "cid" to "c-$key", "value" to json("text" to "x"))
                else 400 to json("error" to "RecordNotFound", "message" to "Could not locate record")
            } else {
                val key = (ParfaitJson.parseToJsonElement(request.body!!.decodeToString()) as JsonObject).need("rkey")
                kept += key
                written += 1
                if (losing) {
                    losing = false
                    throw java.net.SocketTimeoutException("timeout")
                }
                200 to json("uri" to "at://did:plc:me/app.bsky.feed.post/$key", "cid" to "c-$key")
            }
            HttpAnswer(status, okhttp3.Headers.headersOf(), answer.toString().encodeToByteArray())
        }
    }

    @Test
    fun aPostSentUnderItsKeyIsFoundByIt() = runTest {
        val client = XrpcClient(Repo().transport)
        assertNull(client.posted(listOf("3abc"), "did:plc:me"))
        val made = client.post(ThreadPart("hello"), did = "did:plc:me", resolver = client, key = "3abc")
        assertEquals("at://did:plc:me/app.bsky.feed.post/3abc", made.uri)
        assertEquals(listOf(made), client.posted(listOf("3abc"), "did:plc:me"))
        // A thread went out whole or not at all.
        assertNull(client.posted(listOf("3abc", "3abd"), "did:plc:me"))
    }

    @Test
    fun aPostWhoseAnswerIsLostIsFoundRatherThanSentTwice() = runTest {
        val repo = Repo()
        val client = XrpcClient(repo.transport)
        repo.losing = true
        // Gone out though no answer came: found at once.
        assertEquals("c-3abc", client.postOnce(listOf(ThreadPart("hello")), null, "did:plc:me", listOf("3abc"), again = false, client).single().cid)
        // Sent again as it was: found before it's sent.
        assertEquals("c-3abc", client.postOnce(listOf(ThreadPart("hello")), null, "did:plc:me", listOf("3abc"), again = true, client).single().cid)
        assertEquals(1, repo.written)
        // Refused outright: said so, and not looked for.
        val refusing = Recorder { 400 to """{"error":"InvalidRequest","message":"No"}""" }
        assertEquals("No", runCatching { XrpcClient(refusing).postOnce(listOf(ThreadPart("x")), null, "did:plc:me", listOf("3x"), again = false, client) }.exceptionOrNull()?.message)
        assertEquals(1, refusing.sent.size)
    }

    @Test
    fun aDraftSentAgainAsItWasGoesUnderTheSameKeys() {
        var list = DraftList()
        list.start("a", "did:plc:me")
        list.write("one", "a")
        val second = list.addPost("a", text = "two")!!
        val (keys, again) = list.attempt("a", list.outgoing("a"))
        assertTrue(keys.size == 2 && !again)
        // Kept with the draft, for the app closed in between.
        list = ParfaitJson.decodeFromString(DraftList.serializer(), ParfaitJson.encodeToString(DraftList.serializer(), list))
        assertEquals(keys to true, list.attempt("a", list.outgoing("a")))
        // What's only kept of it here isn't a change.
        list.update("a") { it.copy(remoteId = "r", syncedAt = Instant.now()) }
        assertTrue(list.attempt("a", list.outgoing("a")).second)
        // Changed since, it's another; a warning, or who may reply, is a change too.
        list.write("two, really", second)
        val changed = list.attempt("a", list.outgoing("a"))
        assertTrue(changed.first != keys && !changed.second)
        list.update("a") { it.copy(labels = listOf("nudity")) }
        assertFalse(list.attempt("a", list.outgoing("a")).second)
    }
}

class FormattingRunsTest {
    private suspend fun runs(text: String): List<String> {
        val (plain, facets) = Compose.richText(text) { null }
        val bytes = plain.encodeToByteArray()
        return facets.map { String(bytes, it.index.byteStart, it.index.byteEnd - it.index.byteStart) }
    }

    @Test
    fun twoRunsOfTheSameFormattingAreTwo() = runTest {
        assertEquals(listOf("a", "b"), runs("**a** **b**"))
        assertEquals(listOf("I", "you"), runs("*I* said *you*"))
        assertEquals(listOf("aa", "bb"), runs("**aa** **bb**"))
        assertEquals(listOf("one two"), runs("**one two** end"))
    }

    @Test
    fun aMessageIsKnownByWhatItSaysOnceSent() = runTest {
        assertEquals("see the docs **soon**", ChatMessage.said(" see [the docs](example.com/a) **soon** "))
    }
}

class TrackersTest {
    /** Links and text, and what the web makes of them without their trackers (its lib/trackers.ts). */
    private val fromTheWeb = listOf(
        Triple("https://example.com/a?utm_source=x&id=3", "https://example.com/a?id=3", "https://example.com/a?id=3"),
        Triple("https://example.com/a?id=3&UTM_Medium=y#top", "https://example.com/a?id=3#top", "https://example.com/a?id=3#top"),
        Triple("https://example.com/a?utm_source=x#top", "https://example.com/a#top", "https://example.com/a#top"),
        Triple("https://youtu.be/abc?si=XYZ&t=42", "https://youtu.be/abc?t=42", "https://youtu.be/abc?t=42"),
        Triple("https://www.youtube.com/watch?v=abc&si=XYZ&pp=ygU", "https://www.youtube.com/watch?v=abc", "https://www.youtube.com/watch?v=abc"),
        Triple("https://open.spotify.com/track/1?si=abc&context=spotify", "https://open.spotify.com/track/1", "https://open.spotify.com/track/1"),
        Triple("https://x.com/user/status/1?s=20&t=abc", "https://x.com/user/status/1", "https://x.com/user/status/1"),
        Triple("https://example.com/page?s=20&t=abc", "https://example.com/page?s=20&t=abc", "https://example.com/page?s=20&t=abc"),
        Triple("https://shop.example/p?fbclid=1&gclid=2&color=red", "https://shop.example/p?color=red", "https://shop.example/p?color=red"),
        Triple("https://example.com/?igsh=abc", "https://example.com/", "https://example.com/"),
        Triple("https://example.com/plain", "https://example.com/plain", "https://example.com/plain"),
        Triple("not a url", "not a url", "not a url"),
        Triple(
            "look https://example.com/a?utm_campaign=z. and (https://example.com/b?fbclid=1) then https://en.wikipedia.org/wiki/Foo_(bar)?utm_source=x!",
            "look https://example.com/a?utm_campaign=z. and (https://example.com/b?fbclid=1) then https://en.wikipedia.org/wiki/Foo_(bar)?utm_source=x!",
            "look https://example.com/a. and (https://example.com/b) then https://en.wikipedia.org/wiki/Foo_(bar)!",
        ),
        Triple(
            "two https://a.example/x?si=1 https://youtube.com/watch?v=1&si=2, done",
            "two https://a.example/x?si=1 https://youtube.com/watch?v=1&si=2, done",
            "two https://a.example/x?si=1 https://youtube.com/watch?v=1, done",
        ),
        Triple("https://example.com/s?q=a%20b&utm_source=x", "https://example.com/s?q=a%20b", "https://example.com/s?q=a%20b"),
        Triple("https://example.com/s?q=a+b&&utm_source=x&x=1", "https://example.com/s?q=a+b&&x=1", "https://example.com/s?q=a+b&&x=1"),
        Triple("https://example.com?si=1&utm_source=x", "https://example.com?si=1", "https://example.com?si=1"),
        Triple("https://youtube.com/watch?v=1&%73i=2", "https://youtube.com/watch?v=1", "https://youtube.com/watch?v=1"),
        Triple("https://a.com/p?utm_source=x&", "https://a.com/p", "https://a.com/p"),
        Triple("https://a.com/#/route?utm_source=x", "https://a.com/#/route?utm_source=x", "https://a.com/#/route?utm_source=x"),
        Triple("https://a.com/p?id=1&utm_source=x#/r?si=2", "https://a.com/p?id=1#/r?si=2", "https://a.com/p?id=1#/r?si=2"),
    )

    @Test
    fun trackersComeOutAsOnTheWeb() {
        for ((text, url, all) in fromTheWeb) {
            assertEquals(url, Trackers.untrackedUrl(text), text)
            assertEquals(all, Trackers.untracked(text), text)
        }
    }
}

@Suppress("unused")
private val unused = JsonPrimitive(0)
