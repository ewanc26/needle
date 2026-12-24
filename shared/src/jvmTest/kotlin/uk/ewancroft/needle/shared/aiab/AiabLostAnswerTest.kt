package uk.ewancroft.needle.shared.aiab

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import org.junit.Assume.assumeTrue
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.VoteDirection
import uk.ewancroft.needle.shared.space.CircleSnapshot
import uk.ewancroft.needle.shared.write.ForumWriter
import uk.ewancroft.needle.shared.write.SignedInAccount
import uk.ewancroft.needle.shared.write.WriteException

private const val LOST = "the answer was lost on purpose"

/**
 * Sends each call for real, then throws the answer away. This stands in for a
 * connection that drops after the PDS has acted. It is simulated above HTTP.
 *
 * It throws a plain [IOException], so it covers how [ForumWriter] treats an
 * unexpected failure. An account's own [WriteException] is covered by fixtures.
 */
private class LosesTheAnswer(private val real: SignedInAccount) : SignedInAccount {
    override val did get() = real.did

    override suspend fun procedure(method: String, input: JsonObject): JsonObject {
        real.procedure(method, input)
        throw IOException(LOST)
    }
}

/** Skipped unless a sandbox is configured. It deletes what it writes. */
class AiabLostAnswerTest {
    @Test
    fun aWriteWhoseAnswerIsLostCanBeCheckedByItsKey() {
        val sandbox = AiabSandbox.fromEnvironment()
        assumeTrue("set ${AiabSandbox.STATE} to run against a sandbox", sandbox != null)
        val circle = TestCircle(sandbox!!).apply { seed() }
        val near = ForumWriter(circle.circle.did, circle.near)
        val nearCutOff = ForumWriter(circle.circle.did, LosesTheAnswer(circle.near))
        val far = ForumWriter(circle.circle.did, circle.far)
        val farCutOff = ForumWriter(circle.circle.did, LosesTheAnswer(circle.far))
        val reader = sandbox.reader()
        fun read(): CircleSnapshot = runBlocking { reader.read(circle.circle.account.handle) }
            // A writer the reader could not load would make a record look deleted.
            .also { assertEquals(emptyList<String>() to false, it.unreadableWriters to it.truncated) }

        suspend fun lost(uri: String, send: suspend () -> Unit) {
            val failure = assertFailsWith<WriteException> { send() }
            // A real fault in the sandbox must not pass for the simulated one.
            assertEquals(LOST, failure.cause?.message, "${failure.message} ${failure.status} ${failure.code}")
            assertTrue(failure.outcomeUnknown)
            assertEquals(uri, failure.uri)
        }

        try {
            runBlocking {
                val key = near.newRecordKey()
                val uri = circle.uri(circle.near, Nsid.POST, key)
                val commentKey = near.newRecordKey()
                val commentUri = circle.uri(circle.near, Nsid.COMMENT, commentKey)
                var failed: Throwable? = null
                val cleanUpFailures = mutableListOf<Throwable>()
                try {
                    lost(uri) { nearCutOff.createPost("Stored, answer lost", key = key) }
                    val post = read().forum.posts.single { it.uri == uri }
                    assertEquals("Stored, answer lost", post.title)

                    val again = assertFailsWith<WriteException> { near.createPost("Sent again", key = key) }
                    assertEquals("RecordAlreadyExists" to false, again.code to again.outcomeUnknown)
                    val kept = read().forum.posts.single { it.uri == uri }
                    assertEquals(post.cid to post.title, kept.cid to kept.title)

                    // A vote has one key per subject, so sending it again replaces it.
                    val comment = near.createComment(post, "A comment to vote on", key = commentKey)
                    fun votes() = read().forum.votes
                        .filter { it.voterDid == circle.far.did && it.subjectUri == commentUri }
                        .map { it.direction }
                    val voteKey = "${circle.near.did}:$commentKey"
                    lost(circle.uri(circle.far, Nsid.VOTE, voteKey)) {
                        farCutOff.vote(comment, VoteDirection.UP)
                    }
                    assertEquals(listOf(VoteDirection.UP), votes())
                    far.vote(comment, VoteDirection.DOWN)
                    assertEquals(listOf(VoteDirection.DOWN), votes())
                    far.clearVote(commentUri)
                    assertEquals(emptyList(), votes())

                    lost(uri) { nearCutOff.delete(uri) }
                    assertFalse(read().forum.posts.any { it.uri == uri })
                    // Deleting what has gone already is not an error.
                    near.delete(uri)
                } catch (e: Throwable) {
                    failed = e
                    throw e
                } finally {
                    listOf<suspend () -> Unit>(
                        { far.clearVote(commentUri) },
                        { near.delete(commentUri) },
                        { near.delete(uri) },
                    ).forEach { step ->
                        runCatching { step() }
                            .onFailure { failed?.addSuppressed(it) ?: cleanUpFailures.add(it) }
                    }
                }
                assertEquals(emptyList(), cleanUpFailures)
                // A delete succeeds whether or not the record was there, so look.
                val after = read().forum
                assertFalse(after.posts.any { it.uri == uri })
                assertFalse(after.comments.any { it.uri == commentUri })
                assertFalse(after.votes.any { it.subjectUri == commentUri })
            }
        } finally {
            reader.close()
        }
        assertEquals(emptyList(), sandbox.refusedHosts.toList())
    }
}
