package uk.ewancroft.needle.shared.aiab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.VoteDirection
import uk.ewancroft.needle.shared.VoteTally
import uk.ewancroft.needle.shared.space.CircleSnapshot
import uk.ewancroft.needle.shared.write.ForumWriter
import uk.ewancroft.needle.shared.write.WriteException

/**
 * Needle's writer against a real reference PDS, read back with its reader.
 * Skipped unless a sandbox is configured. It deletes what it writes.
 */
class AiabWriteTest {
    @Test
    fun saysNothingWasWrittenWhenSigningInCannotConnect() {
        assumeTrue("set ${AiabSandbox.STATE} to run against a sandbox", AiabSandbox.fromEnvironment() != null)
        // Port 1 on loopback has nothing listening.
        val cutOff = AiabSandbox.fromEnvironment(
            System.getenv() + (AiabSandbox.PROXY to "http://127.0.0.1:1"),
        )!!
        val circle = TestCircle(cutOff)
        val failure = assertFailsWith<WriteException> {
            runBlocking { ForumWriter(circle.circle.did, circle.near).createPost("Never sent") }
        }
        assertFalse(failure.outcomeUnknown)
    }

    @Test
    fun writesAPostCommentsAndAVoteAndTakesThemBack() {
        val sandbox = AiabSandbox.fromEnvironment()
        assumeTrue("set ${AiabSandbox.STATE} to run against a sandbox", sandbox != null)
        val circle = TestCircle(sandbox!!).apply { seed() }
        val near = ForumWriter(circle.circle.did, circle.near)
        // On another PDS from the circle.
        val far = ForumWriter(circle.circle.did, circle.far)
        val reader = sandbox.reader()
        val failures = mutableListOf<Throwable>()
        fun read(): CircleSnapshot = runBlocking { reader.read(circle.circle.account.handle) }
            // A writer the reader could not load would make a record look deleted.
            .also { assertEquals(emptyList<String>() to false, it.unreadableWriters to it.truncated) }
        try {
            runBlocking {
                // Keys are chosen first, so that clean-up reaches a record that was
                // stored even if the answer to its create was lost.
                val key = near.newRecordKey()
                val uri = circle.uri(circle.near, Nsid.POST, key)
                var replies = emptyList<Pair<ForumWriter, String>>()
                var failed: Throwable? = null
                try {
                    val written = near.createPost("Written by Needle", "Body", listOf("Testing"), key)
                    assertEquals(uri, written.uri)
                    val post = read().forum.posts.single { it.uri == uri }
                    assertEquals(written.cid, post.cid)
                    assertEquals("Written by Needle" to listOf("Testing"), post.title to post.topics)

                    // A caller unsure of a write sends the same key again.
                    suspend fun refusesResend(send: suspend () -> Unit) {
                        val again = assertFailsWith<WriteException> { send() }
                        assertEquals("RecordAlreadyExists" to false, again.code to again.outcomeUnknown)
                    }
                    refusesResend { near.createPost("Sent again", key = key) }
                    assertEquals(written.cid, read().forum.posts.single { it.uri == uri }.cid)

                    val commentKey = far.newRecordKey()
                    replies = listOf(far to circle.uri(circle.far, Nsid.COMMENT, commentKey))
                    val comment = far.createComment(post, "A comment from Needle", key = commentKey)
                    refusesResend { far.createComment(post, "Sent again", key = commentKey) }
                    val parent = read().forum.comments.single { it.uri == comment.uri }
                    val nestedKey = near.newRecordKey()
                    replies = replies + (near to circle.uri(circle.near, Nsid.COMMENT, nestedKey))
                    val nested = near.createComment(post, "A reply from Needle", parent, nestedKey)
                    val thread = read()
                    assertEquals(comment.cid, thread.forum.comments.single { it.uri == comment.uri }.cid)
                    val answer = thread.forum.comments.single { it.uri == nested.uri }
                    assertEquals(nested.cid, answer.cid)
                    assertEquals(post.uri to comment.uri, answer.rootUri to answer.parentUri)

                    fun score() = VoteTally.tally(read().forum.votes, circle.far.did)[post.uri]
                    far.vote(written, VoteDirection.UP)
                    assertEquals(VoteDirection.UP, score()?.viewerVote)
                    far.vote(written, VoteDirection.DOWN)
                    assertEquals(-1, score()?.net)
                    far.clearVote(post.uri)
                    assertNull(score())
                } catch (e: Throwable) {
                    failed = e
                    throw e
                } finally {
                    // Each on its own, so that one failure neither leaves the rest
                    // behind nor hides what failed first.
                    val cleanUp = listOf<suspend () -> Unit>({ far.clearVote(uri) }) +
                        replies.map { (writer, uri) -> suspend { writer.delete(uri) } } +
                        suspend { near.delete(uri) }
                    cleanUp.forEach { step ->
                        runCatching { step() }.onFailure { failed?.addSuppressed(it) ?: failures.add(it) }
                    }
                }
                assertEquals(emptyList(), failures)
                val after = read().forum
                val gone = replies.map { it.second } + uri
                assertFalse(after.posts.any { it.uri in gone } || after.comments.any { it.uri in gone })
                assertFalse(after.votes.any { it.subjectUri == uri })
            }
        } finally {
            reader.close()
        }
        assertEquals(emptyList(), sandbox.refusedHosts.toList())
    }
}
