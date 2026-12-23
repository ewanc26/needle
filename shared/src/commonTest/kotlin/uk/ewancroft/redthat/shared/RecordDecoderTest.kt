package uk.ewancroft.redthat.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RecordDecoderTest {
    private fun decodePost(extra: String) = RecordDecoder.post(post(extra = extra), POST_URI, ALICE)

    @Test
    fun mergesTopicAndTopicsWithoutRepeats() {
        val decoded = decodePost(""","topic":"gàidhlig","topics":["cymraeg","gàidhlig"]""")
        assertEquals(listOf("gàidhlig", "cymraeg"), decoded?.topics)
    }

    @Test
    fun requiresTitleAndAValidDate() {
        assertNull(RecordDecoder.post(record(Nsid.POST, "a", """{"createdAt":"$WHEN"}"""), POST_URI, ALICE))
        assertNull(
            RecordDecoder.post(
                record(Nsid.POST, "a", """{"title":"t","createdAt":"yesterday"}"""), POST_URI, ALICE,
            ),
        )
    }

    @Test
    fun keepsAPostWhoseEmbedIsUnknownOrBroken() {
        assertEquals(
            Embed.Unsupported("x.y.z"),
            decodePost(""","embed":{"${'$'}type":"x.y.z"}""")?.embed,
        )
        assertNotNull(decodePost(""","embed":7,"facets":"no","labels":[]"""))
    }

    @Test
    fun refusesNonWebLinks() {
        val type = "${Nsid.POST}#link"
        val embed = decodePost(""","embed":{"${'$'}type":"$type","uri":"javascript:alert(1)"}""")?.embed
        assertEquals(Embed.Unsupported(type), embed)
    }

    @Test
    fun capsCommentImagesAtFour() {
        val image = """{"alt":"","image":{"ref":{"${'$'}link":"bafk"}}}"""
        val images = List(6) { image }.joinToString(",")
        val raw = record(
            Nsid.COMMENT, "c1",
            """{"text":"","createdAt":"$WHEN",
                "reply":{"root":{"uri":"$POST_URI","cid":"c"},"parent":{"uri":"$POST_URI","cid":"c"}},
                "embed":{"${'$'}type":"${Nsid.POST}#images","images":[$images]}}""",
        )
        assertEquals(4, RecordDecoder.comment(raw, uri(BOB, Nsid.COMMENT, "c1"), BOB)?.images?.size)
    }

    @Test
    fun ignoresAnUnknownVoteDirection() {
        assertNull(RecordDecoder.vote(vote("v", POST_URI, "sideways"), BOB))
    }

    @Test
    fun facetOffsetsAreUtf8Bytes() {
        val text = "Fàilte redth.at"
        val facet = """{"index":{"byteStart":8,"byteEnd":16},
            "features":[{"${'$'}type":"app.bsky.richtext.facet#link","uri":"https://redth.at"}]}"""
        val decoded = decodePost(""","text":"$text","facets":[$facet]""")!!
        val segments = Facets.segments(decoded.text, decoded.facets)
        assertEquals(listOf("Fàilte ", "redth.at"), segments.map { it.text })
        assertTrue(segments[1].features.single() is FacetFeature.Link)
    }

    @Test
    fun dropsAFacetThatSplitsACharacter() {
        val facet = """{"index":{"byteStart":2,"byteEnd":4},
            "features":[{"${'$'}type":"app.bsky.richtext.facet#tag","tag":"t"}]}"""
        assertEquals(emptyList(), decodePost(""","text":"Fà!!","facets":[$facet]""")?.facets)
    }

    @Test
    fun rejectsJsonThatIsNotAnObject() {
        assertNull(RawRecord.fromJson(Nsid.POST, "a", "c", "[1]"))
        assertNull(RawRecord.fromJson(Nsid.POST, "a", "c", "{"))
    }
}
