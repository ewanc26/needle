package uk.ewancroft.needle.shared.write

import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import uk.ewancroft.needle.shared.Comment
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.Post
import uk.ewancroft.needle.shared.SpaceRecordUri
import uk.ewancroft.needle.shared.StrongRef
import uk.ewancroft.needle.shared.VoteDirection
import uk.ewancroft.needle.shared.VoteTally
import uk.ewancroft.needle.shared.asText
import uk.ewancroft.needle.shared.isDid
import uk.ewancroft.needle.shared.isRecordKey

/**
 * Writes one account's posts, comments and votes into one circle. Every record
 * goes to the author's own repo in the circle's forum space. Nothing is retried:
 * see [WriteException.outcomeUnknown].
 *
 * A call that is cancelled, or cut off by a coroutine timeout, throws a bare
 * [CancellationException] with the outcome unknown. To be able to check
 * afterwards, choose a post's or comment's key with [newRecordKey] and pass it
 * in. Sending that key again can be refused as `RecordAlreadyExists`, which
 * means the record is there.
 *
 * Votes follow the lexicon's key, the subject's author and record key. So a vote
 * another client filed under some other key is neither replaced nor cleared, and
 * one author's post and comment sharing a record key would share one vote.
 *
 * Success means the author's PDS stored the record. It does not check the
 * circle's policy, so this says nothing about whether the circle shows it.
 *
 * Arguments that cannot make a valid record throw [IllegalArgumentException]
 * before anything is sent.
 */
internal class ForumWriter(
    private val circleDid: String,
    private val account: SignedInAccount,
    private val now: () -> Instant = { Clock.System.now() },
) {
    private val space = "at:space/$circleDid/${Nsid.FORUM_SPACE}/self"

    init {
        require(isDid(circleDid) && isDid(account.did)) { "a circle and an account are named by DID" }
    }

    /** A key for a post or comment about to be written. */
    fun newRecordKey(): String = newTid(now())

    suspend fun createPost(
        title: String,
        text: String = "",
        topics: List<String> = emptyList(),
        key: String = newRecordKey(),
    ): StrongRef = create(Nsid.POST, key, RecordEncoder.post(title, text, topics, time()))

    /** Comments on [post], or replies to [parent], a comment under it. */
    suspend fun createComment(
        post: Post,
        text: String,
        parent: Comment? = null,
        key: String = newRecordKey(),
    ): StrongRef {
        val root = subject(post.uri, post.cid, Nsid.POST)
        val answered = if (parent == null) {
            root
        } else {
            require(parent.rootUri == post.uri) { "that comment is under another post" }
            subject(parent.uri, parent.cid, Nsid.COMMENT)
        }
        return create(Nsid.COMMENT, key, RecordEncoder.comment(text, root, answered, time()))
    }

    /** Votes on a post or comment, replacing any earlier vote on it. */
    suspend fun vote(subject: StrongRef, direction: VoteDirection): StrongRef {
        val key = voteKey(subject.uri)
        require(subject.cid.isNotBlank()) { "a vote names the version it is on" }
        val record = RecordEncoder.vote(subject, direction, time())
        val uri = uri(Nsid.VOTE, key)
        return written(uri, call("putRecord", uri, input(Nsid.VOTE, key, record)))
    }

    /** Takes a vote back. Succeeds if there was none. */
    suspend fun clearVote(subjectUri: String) = remove(Nsid.VOTE, voteKey(subjectUri))

    /** Deletes this account's own post or comment. */
    suspend fun delete(uri: String) {
        val record = inCircle(uri)
        require(record.authorDid == account.did) { "that record belongs to someone else" }
        require(record.collection == Nsid.POST || record.collection == Nsid.COMMENT) {
            "only posts and comments are deleted this way"
        }
        remove(record.collection, record.recordKey)
    }

    // Milliseconds, as other atproto clients write them.
    private fun time() = Instant.fromEpochMilliseconds(now().toEpochMilliseconds())

    private fun uri(collection: String, key: String) =
        SpaceRecordUri.forum(circleDid, account.did, collection, key).uri

    private fun inCircle(uri: String): SpaceRecordUri {
        val record = requireNotNull(SpaceRecordUri.parse(uri)) { "not a space record" }
        require(record.spaceDid == circleDid && record.spaceType == Nsid.FORUM_SPACE && record.spaceKey == "self") {
            "that record is not in this circle's forum"
        }
        return record
    }

    private fun subject(uri: String, cid: String, collection: String): StrongRef {
        require(inCircle(uri).collection == collection) { "expected a $collection record" }
        require(cid.isNotBlank()) { "a reply names the version it answers" }
        return StrongRef(uri, cid)
    }

    private fun voteKey(subjectUri: String): String {
        val subject = inCircle(subjectUri)
        require(subject.collection == Nsid.POST || subject.collection == Nsid.COMMENT) {
            "only posts and comments take votes"
        }
        return VoteTally.recordKey(subject).also {
            require(isRecordKey(it)) { "no valid record key for a vote on that author" }
        }
    }

    private suspend fun create(collection: String, key: String, record: JsonObject): StrongRef {
        require(isTid(key)) { "a post or comment is keyed by a TID" }
        val uri = uri(collection, key)
        return written(uri, call("createRecord", uri, input(collection, key, record)))
    }

    private suspend fun remove(collection: String, key: String) {
        call("deleteRecord", uri(collection, key), input(collection, key, null))
    }

    private fun input(collection: String, key: String, record: JsonObject?) = buildJsonObject {
        put("space", space)
        put("repo", account.did)
        put("collection", collection)
        put("rkey", key)
        if (record != null) put("record", record)
    }

    private suspend fun call(method: String, uri: String, input: JsonObject): JsonObject =
        try {
            account.procedure("com.atproto.space.$method", input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: WriteException) {
            throw WriteException(e.message.orEmpty(), e.outcomeUnknown, e.status, e.code, uri, e.cause)
        } catch (e: Exception) {
            throw WriteException("$method failed", outcomeUnknown = true, uri = uri, cause = e)
        }

    private fun written(uri: String, answer: JsonObject): StrongRef {
        val cid = answer["cid"].asText()
        if (answer["uri"].asText() != uri || cid == null) {
            throw WriteException("the server did not confirm the record", outcomeUnknown = true, uri = uri)
        }
        return StrongRef(uri, cid)
    }
}
