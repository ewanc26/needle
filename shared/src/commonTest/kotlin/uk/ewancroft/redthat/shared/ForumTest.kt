package uk.ewancroft.redthat.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun aLaterNegationLiftsARemovalWhateverTheOrder() {
        fun dated(rkey: String, neg: Boolean, day: Int) = record(
            Nsid.LABEL, rkey,
            """{"uri":"$POST_URI","val":"!hide","neg":$neg,"cts":"2026-12-0${day}T00:00:00Z"}""",
        )
        val labels = listOf(dated("a", false, 1), dated("b", true, 2))
        for (input in listOf(labels, labels.reversed())) {
            val snapshot = Forum.assemble(
                CELTIC,
                listOf(WriterRepo(CELTIC, input), WriterRepo(ALICE, listOf(post("p1")))),
            )
            assertEquals(listOf(POST_URI), snapshot.posts.map { it.uri })
        }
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
