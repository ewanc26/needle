package uk.ewancroft.needle.shared.write

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import uk.ewancroft.needle.shared.Comment
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.Post
import uk.ewancroft.needle.shared.SpaceRecordUri
import uk.ewancroft.needle.shared.StrongRef
import uk.ewancroft.needle.shared.VoteDirection

private const val CIRCLE = "did:plc:circle"
private const val ME = "did:plc:me"
private val AT = Instant.parse("2026-12-24T10:00:00Z")

class ForumWriterTest {
    private class Recorder(private val answer: (JsonObject) -> JsonObject) : SignedInAccount {
        val calls = mutableListOf<Pair<String, JsonObject>>()
        override val did = ME
        override suspend fun procedure(method: String, input: JsonObject): JsonObject {
            calls += method to input
            return answer(input)
        }
    }

    private fun JsonObject.text(key: String) = getValue(key).jsonPrimitive.content

    /** Answers as a PDS would. */
    private fun server() = Recorder { input ->
        buildJsonObject {
            put(
                "uri",
                SpaceRecordUri.forum(CIRCLE, ME, input.text("collection"), input.text("rkey")).uri,
            )
            put("cid", "new-cid")
        }
    }

    private fun writer(account: SignedInAccount) = ForumWriter(CIRCLE, account) { AT }

    private fun uri(collection: String, key: String, circle: String = CIRCLE, author: String = "did:plc:other") =
        SpaceRecordUri.forum(circle, author, collection, key).uri

    private fun post(uri: String = uri(Nsid.POST, "p")) =
        Post(uri, "post-cid", "did:plc:other", "t", "", emptyList(), emptyList(), null, emptyList(), AT)

    private fun comment(root: String) = Comment(
        uri(Nsid.COMMENT, "c"), "comment-cid", "did:plc:other", root, root, "x",
        emptyList(), emptyList(), emptyList(), AT,
    )

    @Test
    fun writesToTheAuthorsOwnRepoInTheCirclesForum() = runTest {
        val server = server()
        val ref = writer(server).createPost("Title")
        val (method, input) = server.calls.single()
        assertEquals("com.atproto.space.createRecord", method)
        assertEquals("at:space/$CIRCLE/at.redth.forum/self", input.text("space"))
        assertEquals(ME, input.text("repo"))
        assertEquals(13, input.text("rkey").length)
        assertEquals(StrongRef(uri(Nsid.POST, input.text("rkey"), author = ME), "new-cid"), ref)
    }

    @Test
    fun aCallerCanKnowTheKeyBeforeSending() = runTest {
        val server = server()
        val writer = writer(server)
        val key = writer.newRecordKey()
        val ref = writer.createPost("Title", key = key)
        assertEquals(uri(Nsid.POST, key, author = ME), ref.uri)
    }

    @Test
    fun aReplyNamesThePostAndTheCommentItAnswers() = runTest {
        val server = server()
        writer(server).createComment(post(), "Hello", comment(post().uri))
        val reply = server.calls.single().second.getValue("record").jsonObject.getValue("reply").jsonObject
        assertEquals(post().uri, reply.getValue("root").jsonObject.text("uri"))
        assertEquals("comment-cid", reply.getValue("parent").jsonObject.text("cid"))
    }

    @Test
    fun aVoteIsKeyedByItsSubjectAndClearedByDeletingIt() = runTest {
        val server = server()
        val subject = post().uri
        writer(server).vote(StrongRef(subject, "post-cid"), VoteDirection.DOWN)
        // A delete answers with an empty object.
        val silent = Recorder { JsonObject(emptyMap()) }
        writer(silent).clearVote(subject)
        assertEquals("com.atproto.space.putRecord", server.calls.single().first)
        assertEquals("did:plc:other:p", server.calls.single().second.text("rkey"))
        assertEquals("com.atproto.space.deleteRecord", silent.calls.single().first)
        assertEquals("did:plc:other:p", silent.calls.single().second.text("rkey"))
    }

    @Test
    fun sendsNothingForWhatDoesNotBelongHere() = runTest {
        val server = server()
        val writer = writer(server)
        val elsewhere = uri(Nsid.POST, "p", circle = "did:plc:elsewhere")
        for (bad in listOf<suspend () -> Unit>(
            { writer.createPost("") },
            { writer.createPost("Title", key = "not-a-tid") },
            { writer.vote(StrongRef(post().uri, " "), VoteDirection.UP) },
            { ForumWriter("a.handle.test", server) },
            { writer.createComment(post(elsewhere), "Hello") },
            { writer.createComment(post(), "Hello", comment(uri(Nsid.POST, "another"))) },
            { writer.createComment(post(uri(Nsid.COMMENT, "c")), "Hello") },
            { writer.vote(StrongRef(elsewhere, "cid"), VoteDirection.UP) },
            { writer.vote(StrongRef(uri(Nsid.TOPICS, "self"), "cid"), VoteDirection.UP) },
            { writer.clearVote("at://did:plc:other/${Nsid.POST}/p") },
            { writer.delete(uri(Nsid.POST, "p")) },
            { writer.delete(uri(Nsid.VOTE, "v", author = ME)) },
        )) assertFailsWith<IllegalArgumentException> { bad() }
        assertTrue(server.calls.isEmpty())
    }

    @Test
    fun saysWhetherAFailedWriteMayHaveHappened() = runTest {
        suspend fun failure(answer: (JsonObject) -> JsonObject): WriteException {
            val account = Recorder(answer)
            val failure = assertFailsWith<WriteException> { writer(account).createPost("Title") }
            // Never retried, and the caller learns which record to look for.
            assertEquals(1, account.calls.size)
            assertTrue(account.calls.single().second.text("rkey") in failure.uri.orEmpty())
            return failure
        }
        assertFalse(failure { throw WriteException.answered("createRecord", 403, "Forbidden") }.outcomeUnknown)
        for (status in listOf(408, 499, 502)) {
            assertTrue(failure { throw WriteException.answered("createRecord", status, null) }.outcomeUnknown)
        }
        assertTrue(failure { throw IllegalStateException("connection lost") }.outcomeUnknown)
        assertTrue(failure { JsonObject(emptyMap()) }.outcomeUnknown)
    }
}
