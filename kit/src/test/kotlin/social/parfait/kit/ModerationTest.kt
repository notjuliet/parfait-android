package social.parfait.kit

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonObject

/** How posts are shown by someone's settings, case by case, as @atcute/bluesky-moderation decides them for the web app. */
class ModerationTest {
    private val me = "did:plc:me"
    private val author = "did:plc:author"
    private val bluesky = Bluesky.LABELER
    private val other = "did:plc:labeler"

    private fun post(
        author: Map<String, Any?> = emptyMap(),
        labels: List<Pair<String, String>> = emptyList(),
        text: String = "hello",
        tags: List<String> = emptyList(),
        embed: Map<String, Any?>? = null,
    ): PostView {
        val uri = "at://${this.author}/app.bsky.feed.post/1"
        val by = mapOf("did" to this.author, "handle" to "author.example") + author
        return PostView.read(
            toJson(
                mapOf(
                    "uri" to uri, "cid" to "c", "author" to by, "indexedAt" to "2026-11-27T12:00:00Z",
                    "record" to mapOf("text" to text, "tags" to tags),
                    "labels" to labels.map { mapOf("src" to it.first, "uri" to uri, "val" to it.second) },
                ) + (embed?.let { mapOf("embed" to it) } ?: emptyMap())
            ) as JsonObject
        )
    }

    private fun options(change: ModerationPreferences.() -> ModerationPreferences = { this }): ModerationOptions {
        val options = ModerationOptions.defaults(me)
        return options.copy(preferences = options.preferences.change())
    }

    private fun shown(post: PostView, options: ModerationOptions, context: DisplayContext) = Moderation.decide(post, options).restrictions(context)

    private fun word(value: String, targets: List<String> = listOf("content"), actorTarget: String? = null, expiresAt: String? = null) =
        KeywordFilter(KeywordFilter.Preference(value = value, targets = targets, actorTarget = actorTarget, expiresAt = expiresAt))

    // Adult content

    @Test
    fun adultContentOffHidesItForGood() {
        val post = post(labels = listOf(bluesky to "porn"))
        assertTrue(shown(post, options(), DisplayContext.CONTENT_LIST).filters.isNotEmpty())
        val media = shown(post, options(), DisplayContext.CONTENT_MEDIA)
        assertTrue(media.blurs.isNotEmpty() && media.noOverride)
    }

    @Test
    fun adultContentOnFollowsEachLabelsSetting() {
        val post = post(labels = listOf(bluesky to "porn"))
        var options = options { copy(adultContentEnabled = true) }
        assertTrue(shown(post, options, DisplayContext.CONTENT_LIST).isEmpty)
        val media = shown(post, options, DisplayContext.CONTENT_MEDIA)
        assertTrue(media.blurs.isNotEmpty() && !media.noOverride)
        options = options.copy(preferences = options.preferences.copy(globalLabelPreferences = mapOf("porn" to LabelPreference.HIDE)))
        assertTrue(shown(post, options, DisplayContext.CONTENT_LIST).filters.isNotEmpty())
        options = options.copy(preferences = options.preferences.copy(globalLabelPreferences = mapOf("porn" to LabelPreference.IGNORE)))
        assertTrue(shown(post, options, DisplayContext.CONTENT_LIST).isEmpty)
        assertTrue(shown(post, options, DisplayContext.CONTENT_MEDIA).isEmpty)
    }

    @Test
    fun anAuthorsOwnLabelCountsButNotOnesTheyMayNotApply() {
        val options = options { copy(adultContentEnabled = true) }
        assertTrue(shown(post(labels = listOf(author to "nudity")), options, DisplayContext.CONTENT_MEDIA).blurs.isNotEmpty())
        // No one hides their own post with a moderator's label.
        assertTrue(shown(post(labels = listOf(author to "!hide")), options, DisplayContext.CONTENT_LIST).isEmpty)
    }

    // Moderators' labels

    @Test
    fun hiddenByModeratorsCannotBeUncovered() {
        val post = post(labels = listOf(bluesky to "!hide"))
        val list = shown(post, options(), DisplayContext.CONTENT_LIST)
        assertTrue(list.filters.isNotEmpty() && list.blurs.isNotEmpty() && list.noOverride)
        val open = shown(post, options(), DisplayContext.CONTENT_VIEW)
        assertTrue(open.blurs.isNotEmpty() && open.noOverride)
    }

    @Test
    fun aWarningCoversButCanBeUncovered() {
        val list = shown(post(labels = listOf(bluesky to "!warn")), options(), DisplayContext.CONTENT_LIST)
        assertTrue(list.filters.isEmpty() && list.blurs.isNotEmpty() && !list.noOverride)
    }

    @Test
    fun aServiceNotSubscribedToIsIgnored() {
        val post = post(labels = listOf(other to "!hide", other to "porn"))
        assertTrue(shown(post, options(), DisplayContext.CONTENT_LIST).isEmpty)
        assertTrue(shown(post, options(), DisplayContext.CONTENT_MEDIA).isEmpty)
    }

    @Test
    fun anAccountsNotesGoOnItsPictureAndItsWarningsUnderEachPost() {
        var options = options { copy(preferencesByLabeler = preferencesByLabeler + (other to emptyMap())) }
        options = options.copy(
            definitions = mapOf(
                other to LabelDefinition.definitions(
                    listOf("posts-a-lot", "scam"),
                    listOf(
                        LabelDefinition.Described("posts-a-lot", "inform", "none", "warn"),
                        LabelDefinition.Described("scam", "alert", "none", "warn"),
                    ),
                )
            )
        )
        val labelled = post(
            author = mapOf(
                "labels" to listOf(
                    mapOf("src" to other, "uri" to author, "val" to "posts-a-lot"),
                    mapOf("src" to other, "uri" to author, "val" to "scam"),
                ),
            ),
        )
        val shown = PostModeration.of(labelled, options)
        assertEquals(listOf("scam"), shown.badges.map { it.name })
        assertEquals(listOf("posts-a-lot"), shown.authorBadges.map { it.name })
        assertTrue(shown.authorBadges.all { it.onAccount && it.labeler == other })
    }

    /** A labeler's label that covers nothing by itself, only pointed out, as one for bots does. */
    @Test
    fun aLabelSetToHideHidesWhateverItCovers() {
        fun set(preference: LabelPreference) = options { copy(preferencesByLabeler = preferencesByLabeler + (other to mapOf("undisclosed-bot" to preference))) }
            .copy(definitions = mapOf(other to LabelDefinition.definitions(listOf("undisclosed-bot"), listOf(LabelDefinition.Described("undisclosed-bot", "alert", "none", "warn")))))
        val onAccount = post(author = mapOf("labels" to listOf(mapOf("src" to other, "uri" to author, "val" to "undisclosed-bot"))))
        val onPost = post(labels = listOf(other to "undisclosed-bot"))
        for (post in listOf(onAccount, onPost)) {
            assertEquals("undisclosed-bot", PostModeration.hiding(post, set(LabelPreference.HIDE))?.label)
            assertNull(PostModeration.hiding(post, set(LabelPreference.WARN)))
            assertNull(PostModeration.hiding(post, set(LabelPreference.IGNORE)))
            // Never one's own.
            assertNull(PostModeration.hiding(post, set(LabelPreference.HIDE).copy(viewer = author)))
        }
        // Not for a muted account or a muted word: those are folded where they are.
        assertNull(PostModeration.hiding(post(author = mapOf("viewer" to mapOf("muted" to true))), options()))
    }

    @Test
    fun aProfilesLabelsComeAsBadgesWithTheirLabeler() {
        var options = options { copy(preferencesByLabeler = preferencesByLabeler + (other to emptyMap())) }
        options = options.copy(
            definitions = mapOf(
                other to LabelDefinition.definitions(
                    listOf("posts-a-lot", "scam"),
                    listOf(
                        LabelDefinition.Described("posts-a-lot", "inform", "none", "warn"),
                        LabelDefinition.Described("scam", "alert", "none", "warn"),
                    ),
                )
            )
        )
        val profile = ProfileBasic(
            did = author, handle = "author.example",
            labels = listOf(Label(other, "at://$author", "posts-a-lot"), Label(other, "at://$author", "scam")),
        )
        val moderation = ProfileModeration.of(profile, options)
        assertTrue(moderation.notices.isEmpty())
        assertEquals(listOf("scam", "posts-a-lot"), moderation.badges.map { it.name })
        assertEquals(listOf(true, false), moderation.badges.map { it.alert })
        assertTrue(moderation.badges.all { it.onAccount && it.labeler == other })
    }

    @Test
    fun aLabelSaysWhatItDoesWhenItsOn() {
        fun shownAs(severity: String, blurs: String) = LabelDefinition.of(LabelDefinition.Described("a", severity, blurs)).shownAs
        // Covering something, it warns, however quietly it's said; so does one that's an alert.
        for (severity in listOf("alert", "inform", "none")) for (blurs in listOf("content", "media")) assertEquals("Warn", shownAs(severity, blurs))
        assertEquals("Warn", shownAs("alert", "none"))
        assertEquals("Show badge", shownAs("inform", "none"))
        assertNull(shownAs("none", "none"))
    }

    @Test
    fun aServicesOwnLabelsActAsItDescribesThem() {
        var options = options { copy(preferencesByLabeler = preferencesByLabeler + (other to emptyMap())) }
        options = options.copy(
            definitions = mapOf(
                other to LabelDefinition.definitions(
                    listOf("spoiler", "rude"),
                    listOf(
                        LabelDefinition.Described("spoiler", "inform", "content", "warn"),
                        LabelDefinition.Described("rude", "alert", "none", "warn"),
                        // Defined but not among its values: not one of its labels.
                        LabelDefinition.Described("unlisted", "alert", "content"),
                    ),
                )
            )
        )
        val spoiler = post(labels = listOf(other to "spoiler"))
        assertTrue(shown(spoiler, options, DisplayContext.CONTENT_LIST).blurs.isNotEmpty())
        val open = shown(spoiler, options, DisplayContext.CONTENT_VIEW)
        assertTrue(open.blurs.isEmpty() && open.informs.isNotEmpty())
        val rude = shown(post(labels = listOf(other to "rude")), options, DisplayContext.CONTENT_LIST)
        assertTrue(rude.blurs.isEmpty() && rude.alerts.isNotEmpty())
        assertEquals("rude", rude.alerts.first().name)
        assertTrue(shown(post(labels = listOf(other to "unlisted")), options, DisplayContext.CONTENT_LIST).isEmpty)

        options = options.copy(
            preferences = options.preferences.copy(
                preferencesByLabeler = options.preferences.preferencesByLabeler + (other to mapOf("spoiler" to LabelPreference.HIDE, "rude" to LabelPreference.IGNORE))
            )
        )
        assertTrue(shown(spoiler, options, DisplayContext.CONTENT_LIST).filters.isNotEmpty())
        assertTrue(shown(post(labels = listOf(other to "rude")), options, DisplayContext.CONTENT_LIST).isEmpty)
    }

    @Test
    fun accountsHiddenFromThoseSignedOutAreShownToThoseSignedIn() {
        val post = post(author = mapOf("labels" to listOf(mapOf("src" to author, "uri" to "at://$author/app.bsky.actor.profile/self", "val" to "!no-unauthenticated"))))
        assertTrue(shown(post, options(), DisplayContext.CONTENT_LIST).isEmpty)
        val list = shown(post, ModerationOptions.defaults(null), DisplayContext.CONTENT_LIST)
        assertTrue(list.filters.isNotEmpty() && list.noOverride)
    }

    @Test
    fun aLabelOnAnAccountCoversItsPicture() {
        val labelled = post(author = mapOf("labels" to listOf(mapOf("src" to bluesky, "uri" to author, "val" to "porn"))))
        val options = options { copy(adultContentEnabled = true) }
        assertTrue(Moderation.decide(labelled.author, options).restrictions(DisplayContext.PROFILE_MEDIA).blurs.isNotEmpty())
        assertTrue(shown(labelled, options, DisplayContext.CONTENT_LIST).blurs.isEmpty())
    }

    // Mutes and blocks

    @Test
    fun aMutedAccountLeavesFeedsAndIsNotedWhenOpened() {
        val post = post(author = mapOf("viewer" to mapOf("muted" to true)))
        val list = shown(post, options(), DisplayContext.CONTENT_LIST)
        assertTrue(list.filters.isNotEmpty() && list.blurs.isNotEmpty() && !list.noOverride)
        assertEquals("Muted account", list.filters.first().name)
        val open = shown(post, options(), DisplayContext.CONTENT_VIEW)
        assertTrue(open.blurs.isEmpty() && open.informs.isNotEmpty())
    }

    @Test
    fun aMuteByListNamesTheList() {
        val post = post(author = mapOf("viewer" to mapOf("muted" to true, "mutedByList" to mapOf("name" to "Noise", "uri" to "at://x"))))
        assertEquals("Muted through the list “Noise”", shown(post, options(), DisplayContext.CONTENT_LIST).filters.first().name)
    }

    @Test
    fun aBlockCannotBeUncovered() {
        for (viewer in listOf(mapOf("blocking" to "at://me/block/1"), mapOf("blockedBy" to true))) {
            val list = shown(post(author = mapOf("viewer" to viewer)), options(), DisplayContext.CONTENT_LIST)
            assertTrue(list.filters.isNotEmpty() && list.blurs.isNotEmpty() && list.noOverride)
        }
    }

    @Test
    fun nothingOfYourOwnIsHiddenFromYou() {
        val options = options { copy(keywordFilters = listOf(word("hello")), globalLabelPreferences = mapOf("nudity" to LabelPreference.HIDE), adultContentEnabled = true) }
        val mine = post(author = mapOf("did" to me, "viewer" to mapOf("muted" to true)), labels = listOf(me to "nudity"))
        val list = shown(mine, options, DisplayContext.CONTENT_LIST)
        assertTrue(list.filters.isEmpty() && list.blurs.isEmpty())
        // Its media is still covered, as others see it, but always there to uncover.
        val media = shown(mine, options, DisplayContext.CONTENT_MEDIA)
        assertTrue(media.blurs.isNotEmpty() && !media.noOverride)
    }

    // Hidden posts and muted words

    @Test
    fun aHiddenPostLeavesFeeds() {
        val post = post()
        assertEquals("Hidden post", shown(post, options { copy(hiddenPosts = listOf(post.uri)) }, DisplayContext.CONTENT_LIST).filters.first().name)
    }

    @Test
    fun aMutedWordIsFoundWholeWhateverItsCase() {
        val cat = word("cat")
        assertTrue(cat.matches("a Cat!") && cat.matches("cat"))
        assertFalse(cat.matches("category") || cat.matches("concat"))
        // Spaces stand for any run of them; signs are taken as they are.
        assertTrue(word("big  cat").matches("a big\ncat"))
        assertTrue(word("c++").matches("I like C++ a lot"))
        assertFalse(word("c++").matches("c"))
        // Not ending in a letter, it's found inside a longer word too.
        assertTrue(word("#").matches("a#b"))
        // Nothing to look for is never found.
        assertFalse(word("  ").matches("anything"))
    }

    private fun quote(text: String = "quoted", viewer: Map<String, Any?> = emptyMap()) = mapOf(
        "\$type" to "app.bsky.embed.record#view",
        "record" to mapOf(
            "\$type" to "app.bsky.embed.record#viewRecord",
            "uri" to "at://did:plc:quoted/app.bsky.feed.post/9", "cid" to "q",
            "author" to mapOf("did" to "did:plc:quoted", "handle" to "quoted.example", "viewer" to viewer),
            "value" to mapOf("text" to text), "indexedAt" to "2026-11-27T11:00:00Z",
        ),
    )

    @Test
    fun aMutedWordIsLookedForWhereverAPostHasWords() {
        val options = options { copy(keywordFilters = listOf(word("spoilers"))) }
        fun muted(post: PostView) = shown(post, options, DisplayContext.CONTENT_LIST).filters.isNotEmpty()
        assertTrue(muted(post(text = "no SPOILERS please")))
        assertFalse(muted(post(text = "nothing to see")))
        assertTrue(muted(post(tags = listOf("spoilers"))))
        assertTrue(muted(post(embed = mapOf("\$type" to "app.bsky.embed.images#view", "images" to listOf(mapOf("thumb" to "https://x.example/t", "fullsize" to "https://x.example/f", "alt" to "spoilers ahead"))))))
        assertTrue(muted(post(embed = mapOf("\$type" to "app.bsky.embed.external#view", "external" to mapOf("uri" to "https://x.example", "title" to "Review", "description" to "Full of spoilers")))))
        assertTrue(muted(post(embed = quote("spoilers inside"))))
        // In the name or words of a list it shares.
        fun list(name: String, words: String) = mapOf(
            "\$type" to "app.bsky.embed.record#view",
            "record" to mapOf(
                "\$type" to "app.bsky.graph.defs#listView", "uri" to "at://a/app.bsky.graph.list/1", "cid" to "c", "name" to name, "description" to words,
                "purpose" to "app.bsky.graph.defs#curatelist", "creator" to mapOf("did" to "did:plc:maker", "handle" to "maker.test"),
            ),
        )
        assertTrue(muted(post(embed = list("All the spoilers", ""))))
        assertTrue(muted(post(embed = list("Films", "with spoilers"))))
        assertFalse(muted(post(embed = list("Films", "as they come out"))))
    }

    @Test
    fun mutedWordsCanSpareThoseFollowedAndRunOut() {
        val followed = post(author = mapOf("viewer" to mapOf("following" to "at://me/follow/1")), text = "spoilers")
        val stranger = post(text = "spoilers")
        var options = options { copy(keywordFilters = listOf(word("spoilers", actorTarget = "exclude-following"))) }
        assertTrue(shown(followed, options, DisplayContext.CONTENT_LIST).isEmpty)
        assertTrue(shown(stranger, options, DisplayContext.CONTENT_LIST).filters.isNotEmpty())
        options = options { copy(keywordFilters = listOf(word("spoilers", expiresAt = "2020-01-01T00:00:00Z"))) }
        assertTrue(shown(stranger, options, DisplayContext.CONTENT_LIST).isEmpty)
        // Muted as a tag only: not found in the text.
        options = options { copy(keywordFilters = listOf(word("spoilers", targets = listOf("tag")))) }
        assertTrue(shown(stranger, options, DisplayContext.CONTENT_LIST).isEmpty)
        assertTrue(shown(post(tags = listOf("spoilers")), options, DisplayContext.CONTENT_LIST).filters.isNotEmpty())
    }

    // Quotes

    @Test
    fun quotingSomeoneMutedLeavesFeedsButCoversOnlyTheQuote() {
        val post = post(embed = quote(viewer = mapOf("muted" to true)))
        val list = shown(post, options(), DisplayContext.CONTENT_LIST)
        assertTrue(list.filters.isNotEmpty() && list.blurs.isEmpty() && list.filters.all { it.downgraded })
        val quoted = assertIs<Embed.Quote.Post>(assertIs<Embed.Record>(post.embed).record).post
        assertTrue(Moderation.decide(quoted, options()).restrictions(DisplayContext.CONTENT_LIST).blurs.isNotEmpty())
    }

    @Test
    fun aQuoteOfSomeoneBlockedIsDecidedByTheBlock() {
        val post = post(
            embed = mapOf(
                "\$type" to "app.bsky.embed.record#view",
                "record" to mapOf(
                    "\$type" to "app.bsky.embed.record#viewBlocked", "uri" to "at://did:plc:quoted/app.bsky.feed.post/9", "blocked" to true,
                    "author" to mapOf("did" to "did:plc:quoted", "viewer" to mapOf("blocking" to "at://me/block/1")),
                ),
            )
        )
        val blocked = assertIs<Embed.Quote.Blocked>(post.embed?.quote)
        assertTrue(blocked.did == "did:plc:quoted" && blocked.viewer?.blocking != null)
        assertTrue(shown(post, options(), DisplayContext.CONTENT_LIST).filters.isNotEmpty())
    }

    // As shown

    @Test
    fun aMutedReplyIsFoldedWhereItIsKeptAndALabelToHideIsNot() {
        val muted = PostModeration.of(post(author = mapOf("viewer" to mapOf("muted" to true))), options())
        assertTrue(muted.isFiltered)
        assertEquals(ModerationCover("Muted account", true), muted.fold)
        val options = options { copy(adultContentEnabled = true, globalLabelPreferences = mapOf("porn" to LabelPreference.HIDE)) }
        val labelled = PostModeration.of(post(labels = listOf(bluesky to "porn")), options)
        assertTrue(labelled.isFiltered)
        assertNull(labelled.fold)
        assertEquals(ModerationCover("Adult content", true), labelled.media)
    }

    @Test
    fun aQuoteOfSomeoneMutedIsFoldedAsACardNotThePostQuotingIt() {
        val post = post(embed = quote(viewer = mapOf("muted" to true)))
        assertNull(PostModeration.of(post, options()).fold)
        val quoted = assertIs<Embed.Quote.Post>(post.embed?.quote).post
        assertEquals("Muted account", PostModeration.of(quoted, options()).fold?.label)
    }

    @Test
    fun onTheirOwnProfileAMutedAccountsPostsAreShown() {
        val muted = post(author = mapOf("viewer" to mapOf("muted" to true)))
        assertNotNull(PostModeration.of(muted, options()).fold)
        assertNull(PostModeration.of(muted, options(), asked = true).fold)
        // A block still folds them, asked for or not.
        val blocked = post(author = mapOf("viewer" to mapOf("blocking" to "at://me/block/1")))
        assertEquals(false, PostModeration.of(blocked, options(), asked = true).fold?.canUncover)
        val profile = ProfileModeration.of(muted.author, options())
        assertTrue(profile.notices == listOf("Muted account") && !profile.isBlocked)
        assertTrue(ProfileModeration.of(blocked.author, options()).isBlocked)
    }

    // Reading settings

    @Test
    fun settingsAreReadFromPreferences() {
        val preferences = AccountPreferences.read(
            ParfaitJson.parseToJsonElement(
                """
                { "preferences": [
                  { "${'$'}type": "app.bsky.actor.defs#adultContentPref", "enabled": true },
                  { "${'$'}type": "app.bsky.actor.defs#contentLabelPref", "label": "nudity", "visibility": "ignore" },
                  { "${'$'}type": "app.bsky.actor.defs#contentLabelPref", "label": "porn", "visibility": "show" },
                  { "${'$'}type": "app.bsky.actor.defs#contentLabelPref", "label": "rude", "visibility": "hide", "labelerDid": "did:plc:labeler" },
                  { "${'$'}type": "app.bsky.actor.defs#contentLabelPref", "label": "old", "visibility": "hide", "labelerDid": "did:plc:gone" },
                  { "${'$'}type": "app.bsky.actor.defs#labelersPref", "labelers": [{ "did": "did:plc:labeler" }, { "did": "did:plc:quiet" }] },
                  { "${'$'}type": "app.bsky.actor.defs#mutedWordsPref", "items": [
                    { "id": "1", "value": "spoilers", "targets": ["content", "tag"], "actorTarget": "all" },
                    { "broken": true } ] },
                  { "${'$'}type": "app.bsky.actor.defs#hiddenPostsPref", "items": ["at://x/app.bsky.feed.post/1"] },
                  { "${'$'}type": "app.bsky.actor.defs#savedFeedsPrefV2", "items": [ { "id": "a", "type": "timeline", "value": "following", "pinned": true } ] },
                  { "${'$'}type": "app.bsky.actor.defs#somethingNew", "whatever": 1 }
                ] }
                """
            ) as JsonObject
        )
        val moderation = preferences.moderation
        assertTrue(moderation.adultContentEnabled)
        assertEquals(mapOf("nudity" to LabelPreference.IGNORE, "porn" to LabelPreference.IGNORE), moderation.globalLabelPreferences)
        assertEquals(listOf("did:plc:labeler", "did:plc:quiet"), preferences.labelers)
        // Subscribed services and Bluesky's count; one no longer subscribed to doesn't.
        assertEquals(
            mapOf(bluesky to emptyMap(), "did:plc:labeler" to mapOf("rude" to LabelPreference.HIDE), "did:plc:quiet" to emptyMap<String, LabelPreference>()),
            moderation.preferencesByLabeler,
        )
        assertEquals(1, moderation.keywordFilters.size)
        assertEquals(listOf("at://x/app.bsky.feed.post/1"), moderation.hiddenPosts)
        assertEquals(1, preferences.savedItems.size)
    }

    @Test
    fun trendsOpenTheirFeedsAndLeaveOutMutedWords() {
        val feed = "did:plc:qrz3lhbyuxbeilrc6nekdqme"
        val body = ParfaitJson.parseToJsonElement(
            """{ "trends": [
              { "displayName": "Pacific storm", "description": "Snow across the West", "link": "/profile/$feed/feed/a1" },
              { "displayName": "A dog", "link": "/profile/$feed/feed/b2" },
              { "displayName": "Somewhere else", "link": "/hashtag/else" },
              { "link": "/profile/$feed/feed/c3" }
            ] }""",
        ) as JsonObject
        val trends = body.arr("trends").lenient(Trend::read)
        assertEquals(
            listOf(
                Trend("Pacific storm", "Snow across the West", "at://$feed/app.bsky.feed.generator/a1"),
                Trend("A dog", "", "at://$feed/app.bsky.feed.generator/b2"),
            ),
            trends,
        )
        fun left(vararg words: KeywordFilter) = trends.filter { !it.isMuted(options { copy(keywordFilters = words.toList()) }) }.map { it.name }
        assertEquals(listOf("Pacific storm", "A dog"), left())
        // In what it's called or what it's about; not one whose time is up.
        assertEquals(listOf("A dog"), left(word("snow")))
        assertEquals(listOf("Pacific storm"), left(word("dog")))
        assertEquals(listOf("Pacific storm", "A dog"), left(word("dog", expiresAt = "2020-01-01T00:00:00Z")))
    }
}
