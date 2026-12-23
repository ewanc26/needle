package uk.ewancroft.redthat.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UriTest {
    @Test
    fun parsesAndRebuildsAPublicUri() {
        val raw = "at://did:plc:alice/org.atgrp.declaration/self"
        assertEquals(raw, AtUri.parse(raw)?.uri)
    }

    @Test
    fun rejectsMalformedPublicUris() {
        for (raw in listOf(
            "https://redth.at",
            "at://redth.at/a.b.c/self",
            "at://did:plc:alice/at.redth.forum.post",
            "at://did:plc:alice/at.redth.forum.post/a/b",
            "at://did:plc:alice/notannsid/self",
            "at://did:plc:alice/a.b.c/..",
            POST_URI,
        )) assertNull(AtUri.parse(raw), raw)
    }

    @Test
    fun parsesAndRebuildsASpaceRecordUri() {
        val parsed = SpaceRecordUri.parse(POST_URI)!!
        assertEquals(CELTIC, parsed.spaceDid)
        assertEquals(ALICE, parsed.authorDid)
        assertEquals("p1", parsed.recordKey)
        assertEquals(POST_URI, parsed.uri)
    }

    @Test
    fun rejectsMalformedSpaceRecordUris() {
        for (raw in listOf(
            "at://did:plc:alice/at.redth.forum.post/p1",
            "at:space/$CELTIC/at.redth.forum/self",
            "$POST_URI/extra",
            "at:space/$CELTIC/at.redth.forum/self/alice.example/at.redth.forum.post/p1",
        )) assertNull(SpaceRecordUri.parse(raw), raw)
    }

    @Test
    fun voteKeyHoldsColonsAndSurvivesAUri() {
        val key = VoteTally.recordKey(SpaceRecordUri.parse(POST_URI)!!)
        assertEquals("did:plc:alice:p1", key)
        assertEquals(key, SpaceRecordUri.parse(uri(BOB, Nsid.VOTE, key))?.recordKey)
    }
}
