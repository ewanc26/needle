package uk.ewancroft.needle.shared.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import uk.ewancroft.needle.shared.ALICE
import uk.ewancroft.needle.shared.CELTIC
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.POST_URI
import uk.ewancroft.needle.shared.WHEN

/** 80 of these are over the 8 MiB response cap, and 50 are under it. */
private const val LONG = 120_000
private const val OVER_CAP = 9 * 1024 * 1024

class CircleReaderPagingTest {
    private val network = FakeNetwork()
    private suspend fun read() = CircleReader(network.client).read(HANDLE)

    /** The cursor and limit of each forum listing for [did], in order. */
    private fun asked(did: String) = network.requests
        .filter { it.url.encodedPath.endsWith("listRecords") && it.url.parameters["repo"] == did }
        .filter { it.url.parameters["space"].orEmpty().endsWith("/${Nsid.FORUM_SPACE}/self") }
        .map { it.url.parameters["cursor"] to it.url.parameters["limit"]!!.toInt() }

    private fun CircleSnapshot.assertWhole(posts: Int) {
        assertEquals(posts, forum.posts.map { it.uri }.toSet().size)
        assertEquals(posts, forum.posts.size)
        assertTrue(unreadableWriters.isEmpty())
        assertFalse(truncated)
    }

    @Test
    fun asksForSmallerPagesWhenAWritersRecordsAreLong() = runTest {
        network.longPosts = mapOf(ALICE to List(80) { LONG })
        read().assertWhole(80)
        assertEquals(listOf(null to 100, null to 50, "50" to 50, "80" to 50), asked(ALICE))
    }

    @Test
    fun opensACircleWhoseOwnRecordsAreLong() = runTest {
        network.longPosts = mapOf(CELTIC to List(80) { LONG })
        // With the one post from the fake circle's ordinary writer.
        read().assertWhole(81)
        assertEquals(listOf(null to 100, null to 50, "50" to 50, "80" to 50), asked(CELTIC))
    }

    @Test
    fun retriesALaterPageFromTheSameCursor() = runTest {
        network.longPosts = mapOf(ALICE to List(100) { 1 } + List(80) { LONG })
        read().assertWhole(180)
        assertEquals(
            listOf(null to 100, "100" to 100, "100" to 50, "150" to 50, "180" to 50),
            asked(ALICE),
        )
    }

    @Test
    fun givesUpOnAWriterWithOneRecordOverTheCap() = runTest {
        network.longPosts = mapOf(ALICE to listOf(OVER_CAP))
        assertEquals(listOf(ALICE), read().unreadableWriters)
        assertEquals(listOf(100, 50, 25, 12, 6, 3, 1), asked(ALICE).map { it.second })
    }

    @Test
    fun showsNothingIfOneOfTheCirclesRecordsIsOverTheCap() = runTest {
        network.longPosts = mapOf(CELTIC to listOf(OVER_CAP))
        assertFailsWith<SpaceReadException> { read() }
    }

    @Test
    fun asksForFewerWritersWhenTheirPageIsTooBig() = runTest {
        network.longWriterPages = true
        assertEquals(1, read().forum.posts.size)
        val limits = network.requests.filter { it.url.encodedPath.endsWith("listWriters") }
            .map { it.url.parameters["limit"] }
        assertEquals(listOf("100", "50", "50", "50"), limits)
    }

    @Test
    fun stopsReadingAWriterAtTheByteLimit() = runTest {
        network.longPosts = mapOf(ALICE to List(400) { LONG })
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertTrue(snapshot.unreadableWriters.isEmpty())
        // Six pages of 50 pass 32 MiB, then one record shows that more is left.
        assertEquals(300, snapshot.forum.posts.size)
        assertEquals(8, asked(ALICE).size)
        assertEquals("300" to 1, asked(ALICE).last())
    }

    @Test
    fun givesTheCirclesOwnRecordsMoreRoomThanAMembers() = runTest {
        network.longPosts = mapOf(CELTIC to List(400) { LONG })
        read().assertWhole(401)
    }

    @Test
    fun showsNothingIfTheCirclesOwnRecordsPassTheirByteLimit() = runTest {
        network.longPosts = mapOf(CELTIC to List(400) { LONG })
        val reader = CircleReader(network.client, circleBytes = 32L * 1024 * 1024)
        assertFailsWith<SpaceReadException> { reader.read(HANDLE) }
    }

    @Test
    fun readsSeveralSeparatePatchesOfLongRecords() = runTest {
        // Two records over the cap together. The gap puts each patch at the start
        // of a full page, so each costs six rejections, and three cost eighteen.
        val patch = List(2) { 4_400_000 } + List(227) { 1 }
        network.longPosts = mapOf(ALICE to patch + patch + patch)
        read().assertWhole(687)
        assertEquals(18, asked(ALICE).zipWithNext().count { (a, b) -> a.first == b.first })
    }

    @Test
    fun asksForFullPagesAgainAfterAPatchOfLongRecords() = runTest {
        network.longPosts = mapOf(ALICE to List(3) { 3 * 1024 * 1024 } + List(500) { 1 })
        read().assertWhole(503)
        val limits = asked(ALICE).map { it.second }
        assertEquals(100, limits.last())
        assertTrue(limits.size < 25, "asked ${limits.size} times")
    }

    @Test
    fun readsPatchesOfLongRecordsThatStartPartWayThroughAPage() = runTest {
        val patch = List(96) { 1 } + List(2) { 4_400_000 } + List(127) { 1 }
        network.longPosts = mapOf(ALICE to patch + patch + patch)
        read().assertWhole(675)
    }

    @Test
    fun doesNotCallAListingCutShortWhenItEndsAtTheByteLimit() = runTest {
        network.longPosts = mapOf(ALICE to List(300) { LONG }, CELTIC to List(300) { LONG })
        read().assertWhole(600)
        assertEquals("300" to 1, asked(ALICE).last())
    }

    @Test
    fun keepsWhatWasReadIfTheCheckForMoreFails() = runTest {
        network.longPosts = mapOf(ALICE to List(300) { LONG } + OVER_CAP)
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertTrue(snapshot.unreadableWriters.isEmpty())
        assertEquals(300, snapshot.forum.posts.size)
    }

    @Test
    fun stopsAskingAfterTooManyRejectedPages() = runTest {
        network.longPosts = mapOf(ALICE to List(100) { 1 })
        network.largestPage = 1
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertTrue(snapshot.unreadableWriters.isEmpty())
        // Six to get down to one record, then one for each of ten more tries at two:
        // seventeen rejections, and 23 records read between them.
        assertEquals(23, snapshot.forum.posts.size)
        assertEquals(17 + 23, asked(ALICE).size)
    }

    @Test
    fun showsNothingIfARemovalMayBePastTheRecordLimit() = runTest {
        network.longPosts = mapOf(CELTIC to List(5000) { 1 })
        network.removedLast = POST_URI
        assertFailsWith<SpaceReadException> { read() }
    }

    @Test
    fun opensACircleWhoseOwnRecordsExactlyFillTheLimit() = runTest {
        network.longPosts = mapOf(CELTIC to List(4999) { 1 })
        network.removedLast = POST_URI
        val snapshot = read()
        // The removal is the last record read, and takes the one ordinary post away.
        assertTrue(POST_URI in snapshot.forum.removed)
        snapshot.assertWhole(4999)
    }

    @Test
    fun cutsAMemberShortOnlyPastTheRecordLimit() = runTest {
        network.longPosts = mapOf(ALICE to List(5000) { 1 })
        read().assertWhole(5000)
        network.longPosts = mapOf(ALICE to List(5001) { 1 })
        val over = read()
        assertTrue(over.truncated)
        assertTrue(over.unreadableWriters.isEmpty())
        assertEquals(5000, over.forum.posts.size)
    }

    @Test
    fun marksAMemberCutShortWhenACursorRepeats() = runTest {
        network.longPosts = mapOf(ALICE to List(150) { 1 })
        network.stuckCursor = setOf(ALICE)
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertTrue(snapshot.unreadableWriters.isEmpty())
        assertEquals(100, snapshot.forum.posts.size)
        assertEquals(2, asked(ALICE).size)
    }

    @Test
    fun showsNothingIfTheCirclesOwnCursorRepeats() = runTest {
        // The removal is after the first page, which is all this server will send.
        network.longPosts = mapOf(CELTIC to List(150) { 1 })
        network.removedLast = POST_URI
        network.stuckCursor = setOf(CELTIC)
        assertEquals(
            "could not read all of the circle's own records",
            assertFailsWith<SpaceReadException> { read() }.message,
        )
    }

    @Test
    fun marksTheReadCutShortWhenTheWritersCursorRepeats() = runTest {
        network.writersStuck = true
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertEquals(1, snapshot.forum.posts.size)
    }

    @Test
    fun takesAnEmptyPageAsTheEndEvenIfItRepeatsTheCursor() = runTest {
        network.longPosts = mapOf(ALICE to List(150) { 1 }, CELTIC to List(150) { 1 })
        network.echoesLastCursor = true
        read().assertWhole(300)
    }

    @Test
    fun takesAnEmptyCursorAsTheEnd() = runTest {
        network.longPosts = mapOf(ALICE to List(50) { 1 }, CELTIC to List(50) { 1 })
        network.emptyEndCursor = true
        read().assertWhole(100)
        assertEquals(1, asked(ALICE).size)
    }

    @Test
    fun marksAMemberCutShortForAnEntryItCannotRead() = runTest {
        val value = """"value":{"title":"T","createdAt":"$WHEN"}"""
        val post = """"collection":"${Nsid.POST}""""
        val broken = listOf(
            "7",
            """{$post,"rkey":"x","cid":"c"}""",
            """{$post,"rkey":"x",$value}""",
            """{$post,"cid":"c",$value}""",
            """{"rkey":"x","cid":"c",$value}""",
            """{$post,"rkey":"not a key","cid":"c",$value}""",
            """{"collection":"","rkey":"x","cid":"c",$value}""",
        )
        for (entry in broken) {
            val network = FakeNetwork()
            network.longPosts = mapOf(ALICE to List(3) { 1 })
            network.lastEntry = mapOf(ALICE to entry)
            val snapshot = CircleReader(network.client).read(HANDLE)
            assertTrue(snapshot.truncated, entry)
            assertTrue(snapshot.unreadableWriters.isEmpty(), entry)
            assertEquals(3, snapshot.forum.posts.size, entry)
        }
    }

    @Test
    fun showsNothingIfOneOfTheCirclesRemovalsCannotBeRead() = runTest {
        network.longPosts = mapOf(CELTIC to List(3) { 1 })
        network.lastEntry = mapOf(
            CELTIC to """{"collection":"${Nsid.LABEL}","rkey":"removal",
                "value":{"uri":"$POST_URI","val":"!takedown"}}""",
        )
        assertEquals(
            "could not read all of the circle's own records",
            assertFailsWith<SpaceReadException> { read() }.message,
        )
    }

    private fun label(value: String) =
        """{"collection":"${Nsid.LABEL}","rkey":"removal","cid":"c","value":$value}"""

    private val garbledLabels = listOf(
        """{"uri":"$POST_URI","val":["!takedown"]}""",
        """{"uri":"$POST_URI"}""",
        """{"uri":7,"val":"!takedown"}""",
        """{"val":"!hide"}""",
    )

    @Test
    fun showsNothingIfOneOfTheCirclesLabelsCannotBeUnderstood() = runTest {
        for (value in garbledLabels) {
            val network = FakeNetwork()
            network.longPosts = mapOf(CELTIC to List(3) { 1 })
            network.lastEntry = mapOf(CELTIC to label(value))
            assertFailsWith<SpaceReadException>(value) { CircleReader(network.client).read(HANDLE) }
        }
    }

    @Test
    fun opensWithAnUnrelatedCircleLabelThatHasNoTarget() = runTest {
        network.longPosts = mapOf(CELTIC to List(3) { 1 })
        network.lastEntry = mapOf(CELTIC to label("""{"val":"spam"}"""))
        read().assertWhole(4)
    }

    @Test
    fun ignoresAMembersGarbledLabel() = runTest {
        network.longPosts = mapOf(ALICE to List(3) { 1 })
        network.lastEntry = mapOf(ALICE to label(garbledLabels.first()))
        read().assertWhole(3)
    }

    @Test
    fun survivesACollectionNameFarTooLongToCheck() = runTest {
        val name = "a.a.a" + ".a".repeat(100_000)
        network.longPosts = mapOf(ALICE to List(3) { 1 })
        network.lastEntry = mapOf(ALICE to """{"collection":"$name","rkey":"x","cid":"c","value":{}}""")
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertEquals(3, snapshot.forum.posts.size)
    }

    @Test
    fun marksTheReadCutShortForAWriterItCannotName() = runTest {
        network.extraWriter = """{"repoRev":"r"}"""
        val snapshot = read()
        assertTrue(snapshot.truncated)
        assertEquals(1, snapshot.forum.posts.size)
    }

    @Test
    fun stopsAtACursorCycleLongerThanOne() = runTest {
        network.longPosts = mapOf(ALICE to List(150) { 1 })
        network.cyclingCursor = setOf(ALICE)
        assertTrue(read().truncated)
        // No cursor, then "a", then "b", which leads back to "a".
        assertEquals(listOf(null, "a", "b"), asked(ALICE).map { it.first })
    }

    @Test
    fun asksForFullPagesOtherwise() = runTest {
        read()
        val limits = network.requests.mapNotNull { it.url.parameters["limit"] }
        assertTrue(limits.isNotEmpty())
        assertTrue(limits.all { it == "100" })
    }
}
