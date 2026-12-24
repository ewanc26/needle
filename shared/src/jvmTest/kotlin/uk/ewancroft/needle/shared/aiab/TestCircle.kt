package uk.ewancroft.needle.shared.aiab

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.SpaceRecordUri

private const val WHEN = "2026-12-01T12:00:00.000Z"
private const val LATER = "2026-12-01T13:00:00.000Z"
/** One more than the reader asks for in a page. */
private const val PAGED_POSTS = 101

/**
 * A made-up circle written into a sandbox. An ordinary account stands in for the
 * group: nothing here runs redthat's group host, joining or permission sets.
 */
internal class TestCircle(sandbox: AiabSandbox) {
    private val accounts = sandbox.accounts.also {
        require(it.size >= 4 && it.map(SandboxAccount::pds).toSet().size >= 2) {
            "the harness needs two PDSes with two users each: aiab create --pds 2 --users-per-pds 2"
        }
    }.groupBy { it.pds }.values.toList()

    val circle = SandboxWriter(sandbox, accounts[0][0])
    /** On the circle's PDS. */
    val near = SandboxWriter(sandbox, accounts[0][1])
    /** On another PDS, so its records have to be found across servers. */
    val far = SandboxWriter(sandbox, accounts[1][0])
    /** Owns a circle that is not public, and writes many posts into the public one. */
    val closed = SandboxWriter(sandbox, accounts[1][1])

    private val forum = "at:space/${circle.account.did}/${Nsid.FORUM_SPACE}/self"

    fun uri(author: SandboxWriter, collection: String, rkey: String) =
        SpaceRecordUri.forum(circle.account.did, author.account.did, collection, rkey).uri

    val notice get() = uri(circle, Nsid.POST, "needle-notice")
    val nearPost get() = uri(near, Nsid.POST, "needle-near")
    val farPost get() = uri(far, Nsid.POST, "needle-far")
    val reply get() = uri(far, Nsid.COMMENT, "needle-reply")
    val nested get() = uri(near, Nsid.COMMENT, "needle-nested")
    val hidden get() = uri(far, Nsid.COMMENT, "needle-hidden")

    /** A post the circle takes down, with a comment under it. */
    val takenDown get() = uri(far, Nsid.POST, "needle-taken-down")
    val orphaned get() = uri(near, Nsid.COMMENT, "needle-orphaned")

    /** Enough posts from one writer that listing them takes a second page. */
    val paged get() = (1..PAGED_POSTS).map { uri(closed, Nsid.POST, pagedKey(it)) }

    private fun pagedKey(number: Int) = "needle-page-$number"

    fun seed() {
        val meta = "at:space/${circle.account.did}/${Nsid.GROUP_META_SPACE}/self"
        circle.createSpace(Nsid.GROUP_META_SPACE, publicRead = true, publicWrite = false)
        circle.createSpace(Nsid.FORUM_SPACE, publicRead = true, publicWrite = true)

        circle.put(meta, Nsid.GROUP_ABOUT, "self") {
            put("displayName", "Needle sandbox circle")
            put("description", "Seeded by the Needle test harness.")
        }
        circle.put(meta, Nsid.GROUP_CONFIG, "self") { put("joinPolicy", "open") }
        circle.put(forum, Nsid.TOPICS, "self") {
            putJsonArray("topics") {
                add(buildJsonObject { put("name", "Testing") })
                add(buildJsonObject { put("name", "Needles") })
            }
            put("createdAt", WHEN)
        }

        post(circle, "needle-notice", "From the circle itself", WHEN)
        post(near, "needle-near", "From the same PDS", WHEN)
        post(far, "needle-far", "From another PDS", LATER)

        for (number in 1..PAGED_POSTS) post(closed, pagedKey(number), "Page filler $number", WHEN)

        comment(far, "needle-reply", nearPost, nearPost, "A reply")
        comment(near, "needle-nested", nearPost, reply, "A reply to the reply")
        comment(far, "needle-hidden", nearPost, nearPost, "To be hidden")
        // The PDS knows this lexicon, which keys its records by TID.
        circle.put(forum, Nsid.LABEL, "3jzfcijpj2z2a") {
            put("uri", hidden)
            put("val", "!hide")
            put("cts", WHEN)
        }

        post(far, "needle-taken-down", "To be taken down", WHEN)
        comment(near, "needle-orphaned", takenDown, takenDown, "Under a post that goes")
        takeDown()

        vote(near, near, "needle-near", nearPost, "up")
        vote(far, near, "needle-near", nearPost, "up")
        vote(circle, near, "needle-near", nearPost, "down")
        vote(near, far, "needle-reply", reply, "up")

        closed.createSpace(Nsid.GROUP_META_SPACE, publicRead = true, publicWrite = false)
        closed.createSpace(Nsid.FORUM_SPACE, publicRead = false, publicWrite = false)
    }

    fun takeDown() = circle.put(forum, Nsid.LABEL, TAKEDOWN_KEY) {
        put("uri", takenDown)
        put("val", "!takedown")
        put("cts", WHEN)
    }

    /** Deletes the label, which is how a circle lifts a removal. */
    fun liftTakedown() = runBlocking {
        circle.procedure(
            "com.atproto.space.deleteRecord",
            buildJsonObject {
                put("space", forum)
                put("repo", circle.account.did)
                put("collection", Nsid.LABEL)
                put("rkey", TAKEDOWN_KEY)
            },
        )
    }

    private fun post(author: SandboxWriter, rkey: String, title: String, at: String) =
        author.put(forum, Nsid.POST, rkey) {
            put("title", title)
            put("text", "Sandbox text.")
            putJsonArray("topics") { add("Testing") }
            put("createdAt", at)
        }

    private fun comment(author: SandboxWriter, rkey: String, root: String, parent: String, text: String) =
        author.put(forum, Nsid.COMMENT, rkey) {
            put("text", text)
            putJsonObject("reply") {
                // Needle reads only the URIs; the CIDs are placeholders.
                putJsonObject("root") { put("uri", root); put("cid", PLACEHOLDER_CID) }
                putJsonObject("parent") { put("uri", parent); put("cid", PLACEHOLDER_CID) }
            }
            put("createdAt", WHEN)
        }

    private fun vote(
        voter: SandboxWriter,
        subjectAuthor: SandboxWriter,
        subjectKey: String,
        subject: String,
        direction: String,
    ) = voter.put(forum, Nsid.VOTE, "${subjectAuthor.account.did}:$subjectKey") {
        putJsonObject("subject") { put("uri", subject); put("cid", PLACEHOLDER_CID) }
        put("direction", direction)
        put("createdAt", WHEN)
    }

    private companion object {
        const val TAKEDOWN_KEY = "3jzfcijpj2z2b"
        const val PLACEHOLDER_CID = "bafyreib2rxk3rybk3aobmv5cjuql3bm2twh4jo5uxgf5kpqcsgz7soitae"
    }
}
