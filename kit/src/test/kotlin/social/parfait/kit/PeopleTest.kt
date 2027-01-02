package social.parfait.kit

import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl

private fun read(json: String) = ParfaitJson.parseToJsonElement(json) as JsonObject

class ChatTest {
    private val convo = """
        { "id": "c1", "rev": "r", "muted": false, "status": "request", "unreadCount": 2,
          "members": [ { "did": "did:plc:me", "handle": "me.test" },
                       { "did": "did:plc:a", "handle": "a.test", "displayName": "Ada" } ],
          "lastMessage": { "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m2", "rev": "r",
                           "text": "hello   there", "sender": { "did": "did:plc:a" },
                           "sentAt": "2026-11-28T10:00:00.000Z",
                           "reactions": [ { "value": "💛", "sender": { "did": "did:plc:me" }, "createdAt": "2026-11-28T10:01:00.000Z" },
                                          { "value": "💛", "sender": { "did": "did:plc:a" }, "createdAt": "2026-11-28T10:02:00.000Z" } ] } }
    """

    @Test
    fun aConversationIsRead() {
        val convo = ChatConvo.read(read(convo))
        assertTrue(convo.isRequest && convo.unreadCount == 2 && convo.isUnread("did:plc:me"))
        assertTrue(convo.title("did:plc:me") == "Ada" && !convo.isGroup("did:plc:me"))
        val last = assertNotNull(convo.lastMessage)
        assertTrue(last.line == "hello there" && last.sender == "did:plc:a" && !last.isDeleted)
        assertEquals(listOf("💛" to listOf("did:plc:me", "did:plc:a")), last.reactionGroups)
        val gone = """{ "${'$'}type": "chat.bsky.convo.defs#deletedMessageView", "id": "m3", "rev": "r", "sender": { "did": "did:plc:a" }, "sentAt": "2026-11-28T10:00:00.000Z" }"""
        assertEquals("Deleted message", ChatMessage.read(read(gone)).line)
    }

    @Test
    fun anAccountBlueskyWontShowIsSaidAsTheWebSaysIt() {
        assertEquals(Unavailable.DEACTIVATED, Unavailable.of(XrpcError(400, "AccountDeactivated", "Account is deactivated")))
        assertEquals(Unavailable.SUSPENDED, Unavailable.of(XrpcError(400, "AccountTakedown", "Account has been suspended")))
        assertEquals(Unavailable.MISSING, Unavailable.of(XrpcError(400, "InvalidRequest", "Profile not found")))
        // Anything else may pass: tried again.
        assertEquals(null, Unavailable.of(XrpcError(502, null, null)))
        assertEquals(null, Unavailable.of(java.io.IOException("offline")))
    }

    @Test
    fun theChatLogIsRead() {
        val page = read(
            """
            { "cursor": "c2", "logs": [
                { "${'$'}type": "chat.bsky.convo.defs#logCreateMessage", "rev": "1", "convoId": "c",
                  "message": { "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m1", "rev": "1", "text": "hi",
                               "sender": { "did": "did:plc:a" }, "sentAt": "2026-11-28T10:00:00.000Z" } },
                { "${'$'}type": "chat.bsky.convo.defs#logAddReaction", "rev": "2", "convoId": "c",
                  "message": { "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m1", "rev": "2", "text": "hi",
                               "sender": { "did": "did:plc:a" }, "sentAt": "2026-11-28T10:00:00.000Z",
                               "reactions": [ { "value": "💛", "sender": { "did": "did:plc:me" }, "createdAt": "2026-11-28T10:01:00.000Z" } ] } },
                { "${'$'}type": "chat.bsky.convo.defs#logDeleteMessage", "rev": "3", "convoId": "c",
                  "message": { "${'$'}type": "chat.bsky.convo.defs#deletedMessageView", "id": "m1", "rev": "3",
                               "sender": { "did": "did:plc:a" }, "sentAt": "2026-11-28T10:00:00.000Z" } },
                { "${'$'}type": "chat.bsky.convo.defs#logMuteConvo", "rev": "4", "convoId": "d" },
                { "${'$'}type": "chat.bsky.convo.defs#logReadConvo", "rev": "5", "convoId": "d" },
                { "${'$'}type": "chat.bsky.convo.defs#logSomethingNew", "rev": "6", "convoId": "d" }
            ] }
            """
        )
        val logs = page.arr("logs").lenient(ChatLog::read)
        assertEquals(listOf(ChatLog.Kind.CREATE_MESSAGE, ChatLog.Kind.ADD_REACTION, ChatLog.Kind.DELETE_MESSAGE, ChatLog.Kind.MUTE_CONVO, ChatLog.Kind.READ_CONVO, null), logs.map { it.kind })
        assertTrue(logs[0].convo == "c" && logs[0].message?.line == "hi")
        assertEquals(listOf(ChatMessage.Reaction("💛", "did:plc:me")), logs[1].message?.reactions)
        assertTrue(logs[2].message?.isDeleted == true && logs[3].message == null)
    }

    @Test
    fun messagesAreGroupedByDayAndBySender() {
        val start = ATProtoDate.parse("2026-11-27T23:50:00.000Z")!!
        fun message(n: Int, sender: String, minutes: Long) = ChatMessage("$n", sender, start.plusSeconds(minutes * 60), "$n")
        val placed = ChatLayout.place(
            listOf(message(1, "a", 0), message(2, "a", 1), message(3, "b", 2), message(4, "b", 20), message(5, "b", 21)), ZoneOffset.UTC,
        )
        assertEquals(listOf(true, false, false, true, false), placed.map { it.startsDay })
        assertEquals(listOf(true, false, true, true, false), placed.map { it.startsRun })
        assertEquals(listOf(false, true, true, false, true), placed.map { it.endsRun })
        val now = ATProtoDate.parse("2026-11-28T12:00:00.000Z")!!
        assertEquals("Today", ChatLayout.day(now, now, ZoneOffset.UTC))
        // The date as the phone writes one, the year only when it's another.
        val written = { what: String -> if ('y' in what) "MMMM d, yyyy" else "MMMM d" }
        assertEquals("November 1", ChatLayout.day(ATProtoDate.parse("2026-11-01T12:00:00.000Z")!!, now, ZoneOffset.UTC, java.util.Locale.ENGLISH, written))
        assertEquals("November 1, 2025", ChatLayout.day(ATProtoDate.parse("2025-11-01T12:00:00.000Z")!!, now, ZoneOffset.UTC, java.util.Locale.ENGLISH, written))
        assertEquals("Yesterday", ChatLayout.day(start, now, ZoneOffset.UTC))
        assertEquals("Tuesday", ChatLayout.day(ATProtoDate.parse("2026-11-24T12:00:00.000Z")!!, now, ZoneOffset.UTC, java.util.Locale.ENGLISH))
    }

    private fun person(id: String, name: String) = """{ "did": "did:plc:$id", "handle": "$id.test", "displayName": "$name" }"""

    private fun convo(id: String, members: List<String>, last: Pair<String, String>?, extra: String = "") = ChatConvo.read(
        ParfaitJson.parseToJsonElement(
            """{ "id": "$id", "rev": "r", "members": [${members.joinToString()}], "muted": false, "unreadCount": 0 $extra
                ${last?.let { (sender, text) -> """, "lastMessage": { "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m", "rev": "r", "text": "$text", "sender": { "did": "$sender" }, "sentAt": "2026-11-28T12:00:00.000Z" }""" } ?: ""} }""",
        ) as JsonObject,
    )

    @Test
    fun groupsAreNamedAndSaidWhoSpoke() {
        val me = "did:plc:me"
        val members = listOf(person("me", "Me"), person("bo", "Bo"), person("cy", "Cy"))
        val group = convo(
            "group", members, "did:plc:cy" to "who's bringing the cake",
            extra = """, "kind": { "${'$'}type": "chat.bsky.convo.defs#groupConvo", "name": "Friday people", "memberCount": 3 }""",
        )
        assertEquals("Friday people", group.title(me))
        assertTrue(group.isGroup(me))
        assertEquals("Cy: who's bringing the cake", group.preview(me))
        val unnamed = convo("unnamed", members, me to "a much longer message")
        assertEquals("Bo, Cy", unnamed.title(me))
        assertTrue(unnamed.preview(me).startsWith("You: a much longer"))
        assertFalse(unnamed.isUnread(me))
        val request = convo("request", listOf(person("me", "Me"), person("flo", "Flo")), "did:plc:flo" to "hi!", extra = """, "status": "request"""")
        assertTrue(request.awaitsAnswer(me) && !request.awaitsAnswer("did:plc:flo"))
    }

    @Test
    fun aReplyCarriesWhatItAnswers() {
        val message = ChatMessage.read(
            read(
                """{ "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m2", "rev": "r", "text": "yes",
                  "sender": { "did": "did:plc:a" }, "sentAt": "2026-11-28T10:00:00.000Z",
                  "replyTo": { "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m1", "rev": "r", "text": "coming\n friday?",
                               "sender": { "did": "did:plc:b" }, "sentAt": "2026-11-28T09:00:00.000Z" } }"""
            )
        )
        assertEquals(ChatMessage.Answered("m1", "did:plc:b", "coming friday?"), message.answers)
        val before = ChatMessage.read(
            read(
                """{ "${'$'}type": "chat.bsky.convo.defs#messageView", "id": "m2", "rev": "r", "text": "yes",
                  "sender": { "did": "did:plc:a" }, "sentAt": "2026-11-28T10:00:00.000Z",
                  "replyTo": { "${'$'}type": "chat.bsky.convo.defs#messageBeforeUserJoinedGroupView" } }"""
            )
        )
        assertNull(before.answers?.sender)
    }

    @Test
    fun whoTakesMessages() {
        fun person(allow: String?, followedBy: Boolean, blocked: Boolean = false) = ProfileBasic(
            "did:plc:them", "them.test", viewer = ProfileBasic.Viewer(blockedBy = blocked, followedBy = if (followedBy) "at://x" else null),
            allowsMessagesFrom = allow,
        )
        val me = "did:plc:me"
        assertTrue(person("all", false).takesMessages(me))
        assertFalse(person("none", true).takesMessages(me))
        assertTrue(person(null, true).takesMessages(me))
        assertFalse(person(null, false).takesMessages(me))
        assertFalse(person("all", true, blocked = true).takesMessages(me))
        assertFalse(person("all", true).takesMessages("did:plc:them"))
        assertEquals("all", ProfileBasic.read(read("""{ "did": "did:plc:a", "handle": "a.test", "associated": { "chat": { "allowIncoming": "all" } } }""")).allowsMessagesFrom)
    }

    @Test
    fun aGroupSaysItsSizeAndItsOwnerIsKnown() {
        val convo = ChatConvo.read(
            read("""{ "id": "c", "rev": "1", "unreadCount": 0, "muted": false, "members": [], "kind": { "${'$'}type": "chat.bsky.convo.defs#groupConvo", "name": "Friday", "memberCount": 5, "memberLimit": 50 } }""")
        )
        assertTrue(convo.memberCount == 5 && convo.memberLimit == 50 && convo.groupName == "Friday")
        val owner = GroupMember.read(read("""{ "did": "did:plc:a", "handle": "a.example", "kind": { "${'$'}type": "chat.bsky.actor.defs#groupConvoMember", "role": "owner" } }"""))
        val member = GroupMember.read(read("""{ "did": "did:plc:b", "handle": "b.example", "kind": { "${'$'}type": "chat.bsky.actor.defs#groupConvoMember", "role": "member" } }"""))
        assertTrue(owner.isOwner && !member.isOwner)
    }

    @Test
    fun aMessagesMarkdownLinkGoesAsItsWordsLinkedAndItsFormattingAsTyped() = runTest {
        val chat = Recorder { 200 to """{ "id": "m1", "rev": "r", "text": "", "sender": { "did": "did:plc:me" }, "sentAt": "2026-12-01T00:00:00Z" }""" }
        XrpcClient(chat).send("see [the docs](example.com/a) **soon**", "c1", resolver = XrpcClient(Recorder { 400 to "{}" }))
        val message = chat.body(0).needObject("message")
        assertEquals("see the docs **soon**", message.str("text"))
        val facets = message.arr("facets")!!.objects
        assertEquals(1, facets.size)
        val index = facets[0].needObject("index")
        assertTrue(index.int("byteStart") == 4 && index.int("byteEnd") == 12)
        assertEquals("https://example.com/a", facets[0].arr("features")!!.objects.first().str("uri"))
    }
}

class ListAndPackTest {
    /** Answers every write, and keeps what was asked, in order. */
    private fun recorder() = Recorder { request ->
        if (request.nsid == "com.atproto.repo.listRecords") {
            200 to """{ "records": [ { "uri": "at://did:plc:me/app.bsky.graph.listitem/i1", "value": { "list": "at://did:plc:me/app.bsky.graph.list/L" } }, { "uri": "at://did:plc:me/app.bsky.graph.listitem/i2", "value": { "list": "at://did:plc:me/app.bsky.graph.list/other" } } ] }"""
        } else 200 to "{}"
    }

    @Test
    fun aNewPackIsItsListTheAccountOnItAndThePackInOneWrite() = runTest {
        val recorder = recorder()
        val uri = XrpcClient(recorder).createStarterPack(PackDraft(" Friday ", "", listOf("at://did:plc:f/app.bsky.feed.generator/x")), "did:plc:me")
        assertTrue(recorder.sent.size == 1 && recorder.sent[0].nsid == "com.atproto.repo.applyWrites")
        val writes = recorder.body(0).arr("writes")!!.objects
        assertEquals(listOf("app.bsky.graph.list", "app.bsky.graph.listitem", "app.bsky.graph.starterpack"), writes.map { it.str("collection") })
        val list = writes[0].needObject("value")
        val item = writes[1].needObject("value")
        val pack = writes[2].needObject("value")
        assertEquals("app.bsky.graph.defs#referencelist", list.str("purpose"))
        assertEquals("did:plc:me", item.str("subject"))
        assertTrue(pack.str("name") == "Friday" && pack.str("list") == item.str("list"))
        assertEquals("at://did:plc:f/app.bsky.feed.generator/x", pack.arr("feeds")!!.objects.first().str("uri"))
        assertTrue(uri.startsWith("at://did:plc:me/app.bsky.graph.starterpack/"))
    }

    @Test
    fun deletingTakesThePackThenItsPeopleThenItsList() = runTest {
        val recorder = recorder()
        XrpcClient(recorder).deleteStarterPack("at://did:plc:me/app.bsky.graph.starterpack/P", "at://did:plc:me/app.bsky.graph.list/L", "did:plc:me")
        assertEquals(
            listOf("com.atproto.repo.deleteRecord", "com.atproto.repo.listRecords", "com.atproto.repo.applyWrites", "com.atproto.repo.deleteRecord"),
            recorder.sent.map { it.nsid },
        )
        assertEquals("app.bsky.graph.starterpack", recorder.body(0).str("collection"))
        assertEquals(listOf("i1"), recorder.body(2).arr("writes")!!.objects.map { it.str("rkey") })
        assertEquals("app.bsky.graph.list", recorder.body(3).str("collection"))
    }

    @Test
    fun aListIsChangedOverTheVersionReadItsKindKept() = runTest {
        val repo = FakeRepo()
        repo.records["app.bsky.graph.list/L"] = json("\$type" to "app.bsky.graph.list", "name" to "Old", "purpose" to "app.bsky.graph.defs#modlist", "createdAt" to "2026-01-01T00:00:00.000Z")
        repo.client.updateList("at://did:plc:me/app.bsky.graph.list/L", ListDraft("  New  ", "", moderation = false), "did:plc:me")
        val list = assertNotNull(repo.record("app.bsky.graph.list", "L"))
        assertTrue(list.str("name") == "New" && list.str("purpose") == "app.bsky.graph.defs#modlist" && list.str("createdAt") == "2026-01-01T00:00:00.000Z")
        assertTrue(ListDraft("a", "", false).fits && !ListDraft(" ", "", false).fits && !ListDraft("x".repeat(65), "", false).fits)
        // Held to its bytes, as Bluesky holds it: fewer characters where each takes several.
        assertTrue(ListDraft("あ".repeat(21), "", false).fits && !ListDraft("あ".repeat(22), "", false).fits)
        assertEquals(21, ListLimits.cut("あ".repeat(30)).length)
        assertEquals("short", ListLimits.cut(" short "))
        assertFalse(PackDraft("p", "", List(4) { "f$it" }).fits)
    }

    @Test
    fun whatSomeoneMadeIsRead() {
        val profile = ProfileDetailed.read(read("""{ "did": "did:plc:a", "handle": "a.test", "associated": { "feedgens": 2, "lists": 0, "starterPacks": 1, "chat": { "allowIncoming": "all" } } }"""))
        assertTrue(profile.feedCount == 2 && profile.listCount == 0 && profile.starterPackCount == 1)
        val list = ListInfo.read(read("""{ "uri": "at://a/app.bsky.graph.list/1", "name": "Spam", "purpose": "app.bsky.graph.defs#modlist", "creator": { "did": "did:plc:a", "handle": "a.test" } }"""))
        assertTrue(list.isModeration && list.name == "Spam")
        val pack = StarterPackInfo.read(read("""{ "uri": "at://a/app.bsky.graph.starterpack/1", "listItemCount": 12, "record": { "name": "", "list": "at://a/app.bsky.graph.list/2" }, "creator": { "did": "did:plc:a", "handle": "a.test" } }"""))
        assertTrue(pack.name == "Starter pack" && pack.people == 12 && pack.list == "at://a/app.bsky.graph.list/2")
        val whole = StarterPack.read(read("""{ "uri": "at://a/app.bsky.graph.starterpack/1", "record": { "name": "Pacific", "description": "Reporters", "list": "at://a/app.bsky.graph.list/2" }, "creator": { "did": "did:plc:a", "handle": "a.test" }, "list": { "uri": "at://a/app.bsky.graph.list/2", "listItemCount": 41 }, "feeds": [ { "uri": "at://a/app.bsky.feed.generator/f", "displayName": "News", "creator": { "did": "did:plc:a", "handle": "a.test" } } ] }"""))
        assertTrue(whole.info.name == "Pacific" && whole.people == 41 && whole.feeds.map { it.displayName } == listOf("News"))
    }
}

class ProfileEditTest {
    @Test
    fun aProfileRecordKeepsWhatItDoesntKnow() = runTest {
        val repo = FakeRepo()
        repo.records["app.bsky.actor.profile/self"] = read(
            """{ "${'$'}type": "app.bsky.actor.profile", "displayName": "julie", "pinnedPost": { "uri": "at://x/app.bsky.feed.post/1", "cid": "c" },
              "labels": { "${'$'}type": "com.atproto.label.defs#selfLabels", "values": [] }, "count": 3, "ok": true, "ratio": 0.5 }"""
        )
        val stored = repo.client.storedProfile("did:plc:me")
        assertEquals("julie", stored.displayName)
        repo.client.saveProfile("did:plc:me", stored, ProfileEdits(" Julie ", "", "she/her"))
        val saved = assertNotNull(repo.record("app.bsky.actor.profile", "self"))
        assertTrue(saved.str("displayName") == "Julie" && saved["description"] == null && saved.str("pronouns") == "she/her")
        assertTrue(saved.obj("pinnedPost") != null && saved.int("count") == 3 && saved.bool("ok") == true && saved.double("ratio") == 0.5)
        assertNotNull(saved.str("createdAt"))
        // Saved elsewhere since it was read: refused, rather than undone.
        val elsewhere = FakeRepo()
        val swapped = XrpcClient(XrpcTransport { request ->
            if (request.nsid == "com.atproto.repo.putRecord") HttpAnswer(400, okhttp3.Headers.headersOf(), """{"error":"InvalidSwap"}""".encodeToByteArray())
            else elsewhere.transport.send(request)
        })
        try {
            swapped.saveProfile("did:plc:me", stored, ProfileEdits("x", "", ""))
            kotlin.test.fail("saved over")
        } catch (_: ProfileChangedElsewhere) {
        }
    }

    @Test
    fun aProfileChangedElsewhereHasNoneOfItsLinksTouched() = runTest {
        val repo = FakeRepo()
        repo.records["app.bsky.actor.profile/self"] = read("""{ "displayName": "julie" }""")
        val stored = repo.client.storedProfile("did:plc:me")
        repo.client.saveProfile("did:plc:me", stored, ProfileEdits("julie, elsewhere", "", ""))
        val link = SavedLink("at://did:plc:me/app.bsky.actor.link/k", "ck", json("url" to "https://a.example/"))
        try {
            repo.client.saveProfile("did:plc:me", stored, ProfileEdits("x", "", "", links = listOf(LinkRow(link.url, "", link)) to emptyList()))
            kotlin.test.fail("saved over")
        } catch (_: ProfileChangedElsewhere) {
        }
        assertTrue(repo.asked.none { it.nsid == "com.atproto.repo.applyWrites" })
        assertEquals("julie, elsewhere", repo.record("app.bsky.actor.profile", "self")?.str("displayName"))
    }

    @Test
    fun aProfilePictureIsCutToItsShape() {
        // Wider than a banner: cut at its sides; taller than one: at its top and bottom.
        val wide = ProfilePicture.middle(4000.0, 1000.0, ProfilePicture.Kind.BANNER.shape)
        assertTrue(kotlin.math.abs(wide.width - 0.75) < 0.0001 && kotlin.math.abs(wide.x - 0.125) < 0.0001 && wide.height == 1.0)
        val square = ProfilePicture.middle(300.0, 600.0, ProfilePicture.Kind.AVATAR.shape)
        assertTrue(square.width == 1.0 && square.height == 0.5 && square.y == 0.25)
        assertEquals(PixelRect(600, 0, 600, 600), ProfilePicture.pixels(Draft.Crop(0.5, 0.0, 0.5, 2.0 / 3), 1200, 900))
        // Kept inside it.
        assertEquals(PixelRect(900, 0, 300, 900), ProfilePicture.pixels(Draft.Crop(0.75, -0.1, 0.5, 1.5), 1200, 900))
    }

    @Test
    fun linkAddressesAreWrittenAsABrowserWould() {
        assertEquals("https://parfait.social/", ProfileLinks.address("parfait.social"))
        assertEquals("https://ko-fi.com/notjuliet", ProfileLinks.address("  https://Ko-fi.com/notjuliet "))
        assertNull(ProfileLinks.address("http://example.com"))
        assertNull(ProfileLinks.address("localhost"))
        assertNull(ProfileLinks.address("mailto:me@example.com"))
        assertNull(ProfileLinks.address(""))
    }

    @Test
    fun aLongPageTitleIsCutToFit() {
        assertEquals("GitHub", ProfileLinks.short("GitHub · Change is constant. GitHub keeps you ahead."))
        val cut = ProfileLinks.short("An extremely long title with no separator anywhere in it at all")
        assertTrue(Text.count(cut) <= ProfileLinks.TITLE_LIMIT && cut.endsWith("…") && "anywhere" !in cut)
        assertEquals("Short", ProfileLinks.short("Short"))
    }

    @Test
    fun linksChangeWhenAddedMovedOrRetitled() {
        val a = LinkRow(url = "a.com")
        val b = LinkRow(url = "b.com")
        assertFalse(ProfileLinks.changed(listOf(a, b), listOf(a, b, LinkRow())))
        assertTrue(ProfileLinks.changed(listOf(a, b), listOf(b, a)))
        assertTrue(ProfileLinks.changed(listOf(a, b), listOf(a.copy(title = "A"), b)))
        assertTrue(ProfileLinks.changed(listOf(a, b), listOf(a)))
        assertTrue(ProfileLinks.changed(listOf(a), listOf(a.copy(icon = LinkRow.LinkIcon.Site))))
        assertTrue(!ProfileLinks.fit(listOf(LinkRow(url = "not a link"))) && ProfileLinks.fit(listOf(a, LinkRow())))
    }

    @Test
    fun aProfilesLinksAreReadWithTheWebsiteBeforeThem() {
        val listed = ProfileDetailed.read(read("""{ "did": "did:plc:a", "handle": "a.test", "website": "https://old.example/", "links": [ { "url": "https://ko-fi.com/x" }, { "url": "https://a.example/", "title": "Mine", "icon": "https://cdn.example/i.png" }, { "url": "ftp://no" } ] }""")).links
        assertTrue(listed.map { it.label } == listOf("Ko-fi", "Mine") && listed[1].icon != null)
        assertTrue(listed[0].shownIcon?.startsWith("https://cardyb.bsky.app/v1/favicon") == true)
        val old = ProfileDetailed.read(read("""{ "did": "did:plc:a", "handle": "a.test", "website": "https://www.old.example/page" }""")).links
        assertEquals(listOf("old.example"), old.map { it.label })
    }

    @Test
    fun linksAreWrittenInOneGoKeepingThoseUnchanged() = runTest {
        val kept = SavedLink("at://did:plc:me/app.bsky.actor.link/k", "ck", json("url" to "https://kept.example/", "title" to "Kept"))
        val gone = SavedLink("at://did:plc:me/app.bsky.actor.link/g", "cg", json("url" to "https://gone.example/"))
        val moved = SavedLink("at://did:plc:me/app.bsky.actor.link/m", "cm", json("url" to "https://same.example/a", "icon" to json("ref" to json("\$link" to "bafy"))))
        val before = listOf(LinkRow(kept.url, kept.title, kept), LinkRow(gone.url, "", gone), LinkRow(moved.url, "", moved))
        val now = listOf(before[0], before[2].copy(url = "same.example/b", title = "B"), LinkRow("new.example"))
        val repo = Recorder { request ->
            if (request.nsid == "com.atproto.repo.applyWrites") 200 to """{ "results": [ { "uri": "at://did:plc:me/app.bsky.actor.link/m", "cid": "cm2" }, { "uri": "at://did:plc:me/app.bsky.actor.link/n", "cid": "cn" }, {} ] }"""
            else 200 to "{}"
        }
        // No site's icon to be had: nothing's fetched from anywhere but the fake.
        val offline = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(404).message("")
                .body(okhttp3.ResponseBody.Companion.run { "".toResponseBody(null) }).build()
        }.build()
        val refs = XrpcClient(repo).writeLinks("did:plc:me", before, now, offline)
        assertEquals(listOf(RecordRef(kept.uri, "ck"), RecordRef("at://did:plc:me/app.bsky.actor.link/m", "cm2"), RecordRef("at://did:plc:me/app.bsky.actor.link/n", "cn")), refs)
        val writes = repo.body(0).arr("writes")!!.objects
        assertEquals(listOf("#update", "#create", "#delete"), writes.map { it.need("\$type").substringAfter('#').let { "#$it" } })
        // The same site: its icon kept; the address and title as now.
        val update = writes[0].needObject("value")
        assertTrue(update.str("url") == "https://same.example/b" && update.str("title") == "B" && update.obj("icon") != null)
        assertEquals("g", writes[2].str("rkey"))
    }
}

class AccountSettingsTest {
    @Test
    fun nothingSaidMeansBlueskysDefaults() = runTest {
        val client = FakeRepo().client
        assertEquals(ChatDeclaration(Incoming.FOLLOWING, Incoming.FOLLOWING), client.chatDeclaration("did:plc:me"))
        assertEquals(PostNotices.FOLLOWERS, client.postNotices("did:plc:me"))
    }

    @Test
    fun changingWhoCanMessageKeepsWhatElseTheRecordSays() = runTest {
        val repo = FakeRepo()
        repo.records["chat.bsky.actor.declaration/self"] = json("\$type" to "chat.bsky.actor.declaration", "allowIncoming" to "following", "somethingNew" to "kept")
        val declaration = repo.client.chatDeclaration("did:plc:me")
        repo.client.setChatDeclaration(declaration.copy(messages = Incoming.NONE), "did:plc:me")
        val stored = repo.record("chat.bsky.actor.declaration", "self")!!
        assertTrue(stored.str("allowIncoming") == "none" && stored.str("allowGroupInvites") == "following" && stored.str("somethingNew") == "kept")
        repo.client.setPostNotices(PostNotices.MUTUALS, "did:plc:me")
        assertEquals(PostNotices.MUTUALS, repo.client.postNotices("did:plc:me"))
    }

    @Test
    fun linksCanBeToBlueskysOwnApp() {
        val post = "at://did:plc:a/app.bsky.feed.post/3abc"
        assertEquals("https://parfait.social/did:plc:a/post/3abc", WebLink.post(post))
        assertEquals("https://bsky.app/profile/did:plc:a/post/3abc", WebLink.post(post, onBsky = true))
        assertEquals("https://bsky.app/profile/did:plc:a", WebLink.profile("did:plc:a", onBsky = true))
    }

    @Test
    fun aProfileSaysWhatYoureToldOfAndWhoTheyLetBeTold() {
        val told = ProfileDetailed.read(read("""{ "did": "did:plc:a", "handle": "a.example", "associated": { "activitySubscription": { "allowSubscriptions": "mutuals" } }, "viewer": { "activitySubscription": { "post": true, "reply": false } } }"""))
        assertEquals(PostSubscription.POSTS, told.postNotices)
        assertEquals(PostNotices.MUTUALS, told.allowsNotices)
        val plain = ProfileDetailed.read(read("""{ "did": "did:plc:b", "handle": "b.example" }"""))
        assertTrue(plain.postNotices == PostSubscription.NONE && !plain.postNotices.isOn && plain.allowsNotices == PostNotices.FOLLOWERS)
    }

    @Test
    fun notificationSettingsReadAndSayWhichFiltersCanFill() {
        val json = """{"${'$'}type":"app.bsky.notification.defs#preferences","chat":{"include":"all","push":true},"follow":{"include":"all","list":false,"push":true},"like":{"include":"follows","list":true,"push":false},"reply":{"include":"all","list":false,"push":true},"mention":{"include":"all","list":false,"push":true},"quote":{"include":"all","list":false,"push":true},"verified":{"list":true,"push":true}}"""
        var prefs = NotificationPreferences.read(read(json))
        assertEquals(NotificationPreferences.From.FOLLOWS, prefs.settings[NotificationPreferences.Kind.LIKE]?.from)
        assertEquals(NotificationPreferences.From.OFF, prefs.settings[NotificationPreferences.Kind.FOLLOW]?.from)
        assertEquals(true, prefs.settings[NotificationPreferences.Kind.VERIFIED]?.list)
        assertTrue(prefs.shows(NotificationFilter.ALL) && !prefs.shows(NotificationFilter.FOLLOWERS) && !prefs.shows(NotificationFilter.CONVERSATIONS))
        val quote = prefs.settings.getValue(NotificationPreferences.Kind.QUOTE).from(NotificationPreferences.From.EVERYONE)
        prefs = prefs.copy(settings = prefs.settings + (NotificationPreferences.Kind.QUOTE to quote))
        assertTrue(prefs.shows(NotificationFilter.CONVERSATIONS))
        assertEquals(NotificationPreferences.Setting("all", true, true), quote)
        assertTrue(prefs.lists(NotificationPreferences.Kind.REPOST))
    }

    @Test
    fun aMutedWordIsKeptAsBlueskyKeepsIt() {
        val word = assertNotNull(MutedWord.read(json("id" to "3abc", "value" to "spoilers", "targets" to listOf("tag"), "actorTarget" to "exclude-following", "expiresAt" to "2026-12-01T00:00:00.000Z")))
        assertTrue(!word.inText && word.excludesFollowing && word.expiresAt != null && word.id == "3abc")
        assertTrue(word.stored.strings("targets") == listOf("tag") && word.stored.str("actorTarget") == "exclude-following")
        assertEquals(listOf("content", "tag"), MutedWord(value = "x").stored.strings("targets"))
    }

    @Test
    fun aTidIsThirteenSortableCharacters() {
        val earlier = RecordKey.tid(Instant.ofEpochSecond(1_700_000_000))
        val later = RecordKey.tid(Instant.ofEpochSecond(1_800_000_000))
        assertTrue(earlier.length == 13 && later.length == 13 && earlier < later)
        assertTrue(earlier.all { it in "234567abcdefghijklmnopqrstuvwxyz" })
        assertEquals(39, Reporting.groups.flatMap { it.reasons }.size)
    }

    @Test
    fun aNameDoesntBreakTheLineItsOn() {
        assertEquals("evil", DisplayName.visible("\u202Eevil"))
        // One someone has: turned round, coloured as in a terminal, and pushed along.
        assertEquals("[01;31m threat oracle", DisplayName.visible("\u202E\u0F7A\u001B[01;31m\u202D" + "\u00A0".repeat(8) + "threat oracle"))
        assertEquals("two lines", DisplayName.visible("two\n\tlines"))
        assertNull(DisplayName.visible("\u202E\u001B\u0F7A \u2069"))
        // What's part of a name stays: accents, joined emoji, a language read from the right, a mark that only settles its direction.
        for (name in listOf("Zoe\u0308", "\uD83D\uDC69\u200D\uD83D\uDCBB dev", "\u0634\u0627\u062F\u064A", "\u05D3\u05E0\u05D4 (she)\u200F", "\u0939\u093F\u0928\u094D\u0926\u0940", "a\u00A0b")) {
            assertEquals(name, DisplayName.visible(name))
        }
    }

    @Test
    fun aNameWithNothingToSeeIsTheHandle() {
        assertEquals("julie", DisplayName.visible("  julie "))
        assertNull(DisplayName.visible("​ㅤ  "))
        assertNull(DisplayName.visible("⠀"))
        assertEquals("Zoë 🦊", DisplayName.visible("Zoë 🦊"))
    }

    @Test
    fun aReplayedProofIsToldApart() {
        fun answer(status: Int, body: String, challenge: String? = null) =
            HttpAnswer(status, if (challenge != null) okhttp3.Headers.headersOf("WWW-Authenticate", challenge) else okhttp3.Headers.headersOf(), body.encodeToByteArray())
        assertTrue(DPoPSender.wasReplayed(answer(400, """{"error":"InvalidDPoPProof","message":"DPoP proof replayed"}""")))
        assertTrue(DPoPSender.wasReplayed(answer(401, "", """DPoP error="invalid_dpop_proof", error_description="DPoP proof replayed"""")))
        assertFalse(DPoPSender.wasReplayed(answer(401, """{"error":"use_dpop_nonce"}""")))
        assertFalse(DPoPSender.wasReplayed(answer(200, """{"message":"DPoP proof replayed"}""")))
    }

    @Test
    fun aMessageThatGotThereIsntSentAgainByItself() = runTest {
        // A server that's had it already, and would take it again under a new proof.
        var asked = 0
        val server = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val replayed = asked++ == 0
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(if (replayed) 401 else 200).message("")
                .body(okhttp3.ResponseBody.Companion.run { (if (replayed) """{"error":"InvalidDPoPProof","message":"DPoP proof replayed"}""" else "{}").toResponseBody(null) }).build()
        }.build()
        val request = okhttp3.Request.Builder().url("https://pds.example/xrpc/x").build()
        val sender = DPoPSender(DPoPKey.software(), server)
        kotlin.test.assertFailsWith<java.io.IOException> { sender.send(request, "token", DPoPSender.Server.RESOURCE, once = true) }
        assertEquals(1, asked)
        // Anything else is: refused only for its proof.
        asked = 0
        assertEquals(200, sender.send(request, "token", DPoPSender.Server.RESOURCE).status)
        assertEquals(2, asked)
    }

    @Test
    fun whatsReadIsAskedForAgainWhenNothingComesBack() = runTest {
        // A connection gone quiet: the first asked on it is never answered.
        val proofs = mutableListOf<String?>()
        var silent = 1
        val server = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            proofs += chain.request().header("DPoP")
            if (proofs.size <= silent) throw java.net.SocketTimeoutException("timeout")
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("")
                .body(okhttp3.ResponseBody.Companion.run { "{}".toResponseBody(null) }).build()
        }.build()
        val sender = DPoPSender(DPoPKey.software(), server)
        val read = okhttp3.Request.Builder().url("https://pds.example/xrpc/x").build()
        assertEquals(200, sender.send(read, "token", DPoPSender.Server.RESOURCE).status)
        // Under a proof of its own, or the server would take it for the first one replayed.
        assertEquals(2, proofs.toSet().size)
        // As anyone, too.
        proofs.clear()
        PublicTransport("https://pds.example".toHttpUrl(), server).send(XrpcRequest(XrpcRequest.Method.GET, "x"))
        assertEquals(2, proofs.size)
        // Once more, and no further.
        proofs.clear()
        silent = 9
        kotlin.test.assertFailsWith<java.net.SocketTimeoutException> { sender.send(read, "token", DPoPSender.Server.RESOURCE) }
        assertEquals(2, proofs.size)
        // What's made or changed never is: it may have got there.
        proofs.clear()
        val write = okhttp3.Request.Builder().url("https://pds.example/xrpc/x").post(okhttp3.RequestBody.Companion.run { ByteArray(0).toRequestBody() }).build()
        kotlin.test.assertFailsWith<java.net.SocketTimeoutException> { sender.send(write, "token", DPoPSender.Server.RESOURCE) }
        assertEquals(1, proofs.size)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun whatsReadWaitsAMomentForTheNetwork() = runTest {
        // A phone just turned on: no way to any server for the first few seconds.
        var asked = 0
        var away = 3
        var why: java.io.IOException = java.net.UnknownHostException("pds.example")
        val client = XrpcClient(XrpcTransport {
            if (++asked <= away) throw why
            HttpAnswer(200, okhttp3.Headers.headersOf(), "{}".encodeToByteArray())
        })
        client.query("x")
        assertEquals(4, asked)
        assertEquals(3_000, testScheduler.currentTime)
        // Not for long.
        asked = 0
        away = 99
        kotlin.test.assertFailsWith<java.net.UnknownHostException> { client.query("x") }
        assertEquals(6, asked)
        // What's made or changed is said to have failed at once; what may have got there isn't this one's to ask again.
        asked = 0
        kotlin.test.assertFailsWith<java.net.UnknownHostException> { client.procedure("x", json()) }
        assertEquals(1, asked)
        asked = 0
        why = java.net.SocketTimeoutException("timeout")
        kotlin.test.assertFailsWith<java.net.SocketTimeoutException> { client.query("x") }
        assertEquals(1, asked)
    }

    @Test
    fun aQuotesAddressIsReadFromItsRecord() {
        assertEquals("at://a/app.bsky.feed.post/1", PostRecord.read(read("""{ "text": "", "embed": { "${'$'}type": "app.bsky.embed.record", "record": { "uri": "at://a/app.bsky.feed.post/1", "cid": "c" } } }""")).quotes)
        assertEquals("at://a/app.bsky.feed.post/2", PostRecord.read(read("""{ "text": "", "embed": { "${'$'}type": "app.bsky.embed.recordWithMedia", "record": { "record": { "uri": "at://a/app.bsky.feed.post/2", "cid": "c" } }, "media": {} } }""")).quotes)
        assertNull(PostRecord.read(read("""{ "text": "hi" }""")).quotes)
        val reply = PostRecord.read(read("""{ "text": "", "reply": { "root": { "uri": "at://r/app.bsky.feed.post/0", "cid": "c" }, "parent": { "uri": "at://r/app.bsky.feed.post/0", "cid": "c" } } }"""))
        assertEquals("at://r/app.bsky.feed.post/0", reply.root("at://me/app.bsky.feed.post/9"))
    }
}
