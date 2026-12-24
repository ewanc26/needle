package uk.ewancroft.needle.shared.write

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.RawRecord
import uk.ewancroft.needle.shared.RecordDecoder
import uk.ewancroft.needle.shared.StrongRef
import uk.ewancroft.needle.shared.VoteDirection

private val AT = Instant.parse("2026-12-24T10:00:00.500Z")

class RecordEncoderTest {
    private fun raw(collection: String, value: JsonObject) = RawRecord(collection, "key", "cid", value)

    @Test
    fun aPostDecodesAsItWasWritten() {
        val record = RecordEncoder.post("Title", "Body", listOf("One", "Two", "One"), AT)
        val post = RecordDecoder.post(raw(Nsid.POST, record), "uri", "did:plc:a")!!
        assertEquals("Title", post.title)
        assertEquals("Body", post.text)
        assertEquals(listOf("One", "Two"), post.topics)
        assertEquals(AT, post.createdAt)
    }

    @Test
    fun aCommentAndAVoteDecodeAsTheyWereWritten() {
        val root = StrongRef("root", "a")
        val parent = StrongRef("parent", "b")
        val comment = RecordDecoder.comment(
            raw(Nsid.COMMENT, RecordEncoder.comment("Hello", root, parent, AT)), "uri", "did:plc:a",
        )!!
        assertEquals("root" to "parent", comment.rootUri to comment.parentUri)
        for (direction in VoteDirection.entries) {
            val vote = RecordDecoder.vote(raw(Nsid.VOTE, RecordEncoder.vote(root, direction, AT)), "did:plc:a")!!
            assertEquals(direction to "root", vote.direction to vote.subjectUri)
        }
    }

    @Test
    fun holdsToTheLexiconsLimits() {
        val ref = StrongRef("uri", "cid")
        RecordEncoder.post("a".repeat(300), "", emptyList(), AT)
        // 300 characters outside the basic plane are 600 UTF-16 units, and still fit.
        RecordEncoder.post("😀".repeat(300), "", emptyList(), AT)
        for (bad in listOf<() -> Unit>(
            { RecordEncoder.post(" ", "", emptyList(), AT) },
            { RecordEncoder.post("a".repeat(301), "", emptyList(), AT) },
            { RecordEncoder.post("t", "a".repeat(40_001), emptyList(), AT) },
            { RecordEncoder.post("t", "", (1..11).map { "$it" }, AT) },
            { RecordEncoder.post("t", "", listOf("a".repeat(65)), AT) },
            { RecordEncoder.post("t", "", listOf(""), AT) },
            { RecordEncoder.comment("  ", ref, ref, AT) },
            { RecordEncoder.comment("a".repeat(10_001), ref, ref, AT) },
        )) assertFailsWith<IllegalArgumentException> { bad() }
    }

    @Test
    fun makesSortableTids() {
        val earlier = newTid(AT, clockId = 1023)
        val later = newTid(Instant.fromEpochMilliseconds(AT.toEpochMilliseconds() + 1), clockId = 0)
        assertEquals(13, earlier.length)
        assertTrue(earlier < later)
        // The reference encoding of the zero and one values.
        assertEquals("2222222222222", newTid(Instant.fromEpochMilliseconds(0), clockId = 0))
        assertEquals("2222222222223", newTid(Instant.fromEpochMilliseconds(0), clockId = 1))
    }
}
