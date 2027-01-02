package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject

private fun read(json: String) = ParfaitJson.parseToJsonElement(json) as JsonObject

class InboxTest {
    @Test
    fun aReportSaysWhatItWasAboutAndWhatCameOfIt() {
        val report = ModInbox.Report.read(
            read(
                """{ "id": 7, "isRead": false, "reasonType": "tools.ozone.report.defs#reasonMisleadingSpam",
                  "subject": { "${'$'}type": "com.atproto.repo.strongRef", "uri": "at://did:plc:a/app.bsky.feed.post/1", "cid": "c" },
                  "status": "resolved", "lastActionTaken": "labelApplied", "createdAt": "2026-11-01T00:00:00Z", "updatedAt": "2026-11-02T00:00:00Z" }"""
            )
        )
        assertEquals("Spam", Reporting.name(report.reasonType))
        assertTrue(report.subject.what == "post" && report.outcome == "Label added" && !report.isRead)
        assertEquals("Rude or harassing", Reporting.name("com.atproto.moderation.defs#reasonRude"))
        assertEquals("Reverse something new", ModInbox.actionName("reverseSomethingNew"))
    }

    @Test
    fun somethingActionedCanBeAppealedUntilAnAppealsPending() = runTest {
        fun item(appeal: String) = ModInbox.Actioned.read(
            read(
                """{ "subject": { "${'$'}type": "com.atproto.admin.defs#repoRef", "did": "did:plc:me" },
                  "enforcement": { "state": "labeled", "labels": ["spam"] }, "availableActions": ["appeal"],
                  "appeal": { "state": "$appeal" },
                  "latestAction": { "id": 3, "type": "labelApplied", "createdAt": "2026-11-01T00:00:00Z",
                    "policies": [ { "key": "spam", "displayName": "Spam", "link": "https://bsky.social/about/support/community-guidelines" } ] },
                  "createdAt": "2026-11-01T00:00:00Z", "updatedAt": "2026-11-02T00:00:00Z" }"""
            )
        )
        val open = item("none")
        assertTrue(open.canAppeal && open.done == "Labelled: spam" && open.subject.what == "account")
        assertEquals("Spam", open.action?.policies?.first()?.name)
        assertFalse(item("pending").canAppeal)
        assertEquals("Appeal pending", item("pending").appeal?.words)
        // Appealed with its action and what it's about.
        val inbox = Recorder { 200 to "{}" }
        XrpcClient(inbox).appeal(open, "  it isn't spam ")
        val sent = inbox.body(0)
        assertEquals(3, sent.needObject("action").int("id"))
        assertEquals(json("\$type" to "com.atproto.admin.defs#repoRef", "did" to "did:plc:me"), sent.obj("subject"))
        assertEquals("it isn't spam", sent.str("reason"))
    }

    @Test
    fun onlyASignInThatAskedMayReadIt() {
        assertTrue(mayReadInbox("atproto rpc:tools.ozone.inbox.listReports?aud=did:plc:x%23atproto_labeler"))
        assertFalse(mayReadInbox("atproto include:app.bsky.authFullApp?aud=x"))
        assertTrue(mayReadInbox(OAuthScope.full()))
        assertEquals("Good standing", ModInbox.Standing.read(read("""{ "standing": "good" }""")).words)
        assertEquals("Active strikes", ModInbox.Standing.read(read("""{ "standing": "warning", "hasActiveStrikes": true }""")).detail)
    }
}

class TranslationTest {
    /** Posts, their translations, and the mentions, links and hashtags the web finds again in them (its facetsIn), by byte. */
    private val fromTheWeb = listOf(
        """{"original":"Regardez @pds.ls et example.com/a 🧁 #France🇫🇷 #photo","translated":"Look at @pds.ls and example.com/a 🧁 #France🇫🇷 #photography #photo","facets":[{"index":{"byteStart":9,"byteEnd":16},"features":[{"${'$'}type":"app.bsky.richtext.facet#mention","did":"did:plc:x"}]},{"index":{"byteStart":20,"byteEnd":33},"features":[{"${'$'}type":"app.bsky.richtext.facet#link","uri":"https://example.com/a"}]},{"index":{"byteStart":39,"byteEnd":54},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"France🇫🇷"}]},{"index":{"byteStart":55,"byteEnd":61},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"photo"}]}],"expected":[{"index":{"byteStart":8,"byteEnd":15},"features":[{"${'$'}type":"app.bsky.richtext.facet#mention","did":"did:plc:x"}]},{"index":{"byteStart":20,"byteEnd":33},"features":[{"${'$'}type":"app.bsky.richtext.facet#link","uri":"https://example.com/a"}]},{"index":{"byteStart":39,"byteEnd":54},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"France🇫🇷"}]},{"index":{"byteStart":55,"byteEnd":67},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"photography"}]},{"index":{"byteStart":68,"byteEnd":74},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"photo"}]}]}""",
        """{"original":"#tag et #tag encore, voir ça","translated":"#tag and #tag again, see ça #nouveau","facets":[{"index":{"byteStart":0,"byteEnd":4},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"tag"}]},{"index":{"byteStart":8,"byteEnd":12},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"tag"}]}],"expected":[{"index":{"byteStart":0,"byteEnd":4},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"tag"}]},{"index":{"byteStart":9,"byteEnd":13},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"tag"}]},{"index":{"byteStart":29,"byteEnd":37},"features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"nouveau"}]}]}""",
        """{"original":"日本語 @a.bsky.social です","translated":"Japanese @a.bsky.social_x is @a.bsky.social","facets":[{"index":{"byteStart":10,"byteEnd":24},"features":[{"${'$'}type":"app.bsky.richtext.facet#mention","did":"did:plc:a"}]}],"expected":[{"index":{"byteStart":29,"byteEnd":43},"features":[{"${'$'}type":"app.bsky.richtext.facet#mention","did":"did:plc:a"}]}]}""",
    )

    @Test
    fun aTranslationKeepsThePostsLinksAsTheWebFindsThem() {
        for (case in fromTheWeb.map(::read)) {
            val found = Translation.facets(case.need("translated"), case.need("original"), case.arr("facets").lenient(Facet::read))
            assertEquals(case.arr("expected").lenient(Facet::read), found, case.need("translated"))
        }
    }

    @Test
    fun theWorkersRefusalsSayWhy() {
        fun answer(status: Int, body: String) = HttpAnswer(status, okhttp3.Headers.headersOf(), body.encodeToByteArray())
        assertEquals("a cat", AltText.text(answer(200, """{ "text": " a cat " }""")))
        assertIs<WorkerFailure.TooMany>(runCatching { AltText.text(answer(429, "")) }.exceptionOrNull())
        assertIs<WorkerFailure.NotSetUp>(runCatching { AltText.text(answer(503, "")) }.exceptionOrNull())
        assertIs<WorkerFailure.Failed>(runCatching { AltText.text(answer(200, """{ "text": "  " }""")) }.exceptionOrNull())
    }
}

class LabelerTest {
    @Test
    fun subscribingAddsALabelerOnceAndUnsubscribingKeepsItsLabelsSettings() = runTest {
        val repo = FakeRepo(
            listOf(
                json("\$type" to "app.bsky.actor.defs#labelersPref", "labelers" to listOf(json("did" to "did:plc:a"))),
                json("\$type" to "app.bsky.actor.defs#contentLabelPref", "label" to "spam", "visibility" to "hide", "labelerDid" to "did:plc:a"),
            )
        )
        repo.client.setLabeler("did:plc:b", subscribed = true)
        repo.client.setLabeler("did:plc:b", subscribed = true)
        repo.client.setLabeler("did:plc:a", subscribed = false)
        val pref = repo.preferences.first { it.lexiconType == "app.bsky.actor.defs#labelersPref" }
        assertEquals(listOf("did:plc:b"), pref.arr("labelers")!!.objects.map { it.str("did") })
        assertTrue(repo.preferences.any { it.str("labelerDid") == "did:plc:a" })
    }

    @Test
    fun aLabelersLabelIsSetApartFromBlueskysKindOfTheSameName() = runTest {
        val repo = FakeRepo(listOf(json("\$type" to "app.bsky.actor.defs#contentLabelPref", "label" to "rude", "visibility" to "warn")))
        repo.client.setVisibility(LabelPreference.HIDE, "rude", labeler = "did:plc:a")
        repo.client.setVisibility(LabelPreference.IGNORE, "rude", labeler = "did:plc:a")
        val labels = repo.preferences.filter { it.str("label") == "rude" }
        assertEquals(2, labels.size)
        assertEquals("warn", labels.first { it["labelerDid"] == null }.str("visibility"))
        assertEquals("ignore", labels.first { it.str("labelerDid") == "did:plc:a" }.str("visibility"))
    }

    @Test
    fun readsAskForTheLabelersSubscribedToAsTheyAreNow() = runTest {
        val server = Recorder { 200 to """{ "preferences": [] }""" }
        val accepted = AcceptedLabelers(Bluesky.labelers())
        val client = XrpcClient(server, Bluesky.APP_VIEW_PROXY, accepted)
        client.preferences()
        assertEquals("${Bluesky.LABELER};redact", server.sent[0].headers["atproto-accept-labelers"])
        accepted.dids = Bluesky.labelers(listOf("did:plc:a"))
        client.preferences()
        assertEquals("${Bluesky.LABELER};redact, did:plc:a", server.sent[1].headers["atproto-accept-labelers"])
        assertEquals(Bluesky.APP_VIEW_PROXY, server.sent[1].headers["atproto-proxy"])
    }

    @Test
    fun aLabelersProfileSaysSoAndItsLabelsAreListed() = runTest {
        assertTrue(ProfileDetailed.read(read("""{ "did": "did:plc:a", "handle": "mod.example", "associated": { "labeler": true } }""")).isLabeler)
        val services = Recorder {
            200 to """{ "views": [ { "creator": { "did": "did:plc:lab", "handle": "lab.example" }, "policies": { "labelValues": ["spam-ring", "!hide"], "labelValueDefinitions": [
              { "identifier": "spam-ring", "severity": "alert", "blurs": "content", "locales": [ { "lang": "fr", "name": "Réseau", "description": "x" }, { "lang": "en", "name": "Spam ring", "description": "y" } ] },
              { "identifier": "!hide", "severity": "alert", "blurs": "content", "locales": [] } ] } } ] }"""
        }
        val details = assertNotNull(XrpcClient(services).labeler("did:plc:lab"))
        assertEquals(listOf("spam-ring"), details.labels.map { it.identifier })
        assertEquals("Spam ring", details.labels[0].words?.name)
    }

    @Test
    fun someoneLiveSaysWhereToWatch() {
        fun who(active: Boolean?, expires: String = "2999-01-01T00:00:00Z", disabled: Boolean = false): ProfileBasic {
            val isActive = active?.let { """, "isActive": $it""" } ?: ""
            return ProfileBasic.read(
                read(
                    """{ "did": "did:plc:a", "handle": "a.example",
                      "status": { "status": "app.bsky.actor.status#live", "expiresAt": "$expires"$isActive, "isDisabled": $disabled,
                        "embed": { "${'$'}type": "app.bsky.embed.external#view", "external": {
                          "uri": "https://www.youtube.com/live/abc", "title": "24 hours live", "description": "",
                          "thumb": "https://cdn.bsky.app/img/feed_thumbnail/plain/x" } } } }"""
                )
            )
        }
        val stream = assertNotNull(who(true).live)
        assertEquals("https://www.youtube.com/live/abc", stream.url)
        assertTrue(stream.title == "24 hours live" && stream.host == "youtube.com" && stream.thumb != null)
        assertNull(who(false).live)
        assertNull(who(null, expires = "2020-01-01T00:00:00Z").live)
        assertNull(who(true, disabled = true).live)
        assertNull(ProfileBasic.read(read("""{ "did": "did:plc:b", "handle": "b.example" }""")).live)
    }
}
