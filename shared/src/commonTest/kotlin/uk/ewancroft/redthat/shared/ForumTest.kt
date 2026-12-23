package uk.ewancroft.redthat.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class ForumTest {
    private fun topics(name: String) =
        record(Nsid.TOPICS, "self", """{"topics":[{"name":"$name"}],"createdAt":"$WHEN"}""")

    private fun label(target: String, value: String) =
        record(Nsid.LABEL, "l-${value.drop(1)}", """{"uri":"$target","val":"$value"}""")

    @Test
    fun trustsTopicsAndRemovalsFromTheCircleOnly() {
        val snapshot = Forum.assemble(
            CELTIC,
            listOf(
                WriterRepo(CELTIC, listOf(topics("gaeilge"), label(uri(ALICE, Nsid.POST, "p2"), "!hide"))),
                WriterRepo(ALICE, listOf(post("p1"), post("p2"), topics("spam"), label(POST_URI, "!takedown"))),
            ),
        )
        assertEquals(listOf("gaeilge"), snapshot.topics?.names)
        assertEquals(listOf(POST_URI), snapshot.posts.map { it.uri })
    }

    @Test
    fun anExpiredRemovalNoLongerApplies() {
        val hide = record(
            Nsid.LABEL, "a",
            """{"uri":"$POST_URI","val":"!hide","cts":"$WHEN","exp":"2026-12-05T00:00:00Z"}""",
        )
        val repos = listOf(WriterRepo(CELTIC, listOf(hide)), WriterRepo(ALICE, listOf(post("p1"))))
        fun posts(now: String) = Forum.assemble(CELTIC, repos, Instant.parse(now)).posts.size
        assertEquals(0, posts("2026-12-04T00:00:00Z"))
        assertEquals(1, posts("2026-12-06T00:00:00Z"))
    }

    @Test
    fun dropsAReplyWhoseParentIsAnotherPost() {
        val other = uri(ALICE, Nsid.POST, "p2")
        val snapshot = Forum.assemble(
            CELTIC,
            listOf(WriterRepo(BOB, listOf(comment("c1", parent = other), comment("c2", POST_URI)))),
        )
        assertEquals(listOf(uri(BOB, Nsid.COMMENT, "c2")), snapshot.comments.map { it.uri })
    }

    @Test
    fun dropsRecordsThatPointAtAnotherCircle() {
        val elsewhere = uri(ALICE, Nsid.POST, "p1", circle = NEWS)
        val snapshot = Forum.assemble(
            CELTIC,
            listOf(
                WriterRepo(
                    BOB,
                    listOf(
                        comment("c1", parent = elsewhere, root = elsewhere),
                        vote("v1", elsewhere, "up"),
                        vote("v2", POST_URI, "up"),
                    ),
                ),
            ),
        )
        assertTrue(snapshot.comments.isEmpty())
        assertEquals(listOf(POST_URI), snapshot.votes.map { it.subjectUri })
    }

    @Test
    fun takesTheVoterFromTheRepoNotTheRecordKey() {
        val snapshot = Forum.assemble(
            CELTIC,
            listOf(WriterRepo(BOB, listOf(vote("did:plc:alice:p1", POST_URI, "up")))),
        )
        assertEquals(BOB, snapshot.votes.single().voterDid)
    }
}
