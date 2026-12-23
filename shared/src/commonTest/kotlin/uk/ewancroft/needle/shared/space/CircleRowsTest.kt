package uk.ewancroft.needle.shared.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import uk.ewancroft.needle.shared.ALICE
import uk.ewancroft.needle.shared.BOB
import uk.ewancroft.needle.shared.CELTIC
import uk.ewancroft.needle.shared.CircleInfo
import uk.ewancroft.needle.shared.Forum
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.POST_URI
import uk.ewancroft.needle.shared.WHEN
import uk.ewancroft.needle.shared.WriterRepo
import uk.ewancroft.needle.shared.comment
import uk.ewancroft.needle.shared.post
import uk.ewancroft.needle.shared.record
import uk.ewancroft.needle.shared.uri
import uk.ewancroft.needle.shared.vote

class CircleRowsTest {
    private fun cu(rkey: String) = uri(BOB, Nsid.COMMENT, rkey)

    private val hideA = record(Nsid.LABEL, "l", """{"uri":"${cu("a")}","val":"!hide","cts":"$WHEN"}""")

    private fun snapshot(vararg labels: uk.ewancroft.needle.shared.RawRecord) = CircleSnapshot(
        info = CircleInfo(CELTIC, "Test", null, null, "open"),
        forum = Forum.assemble(
            CELTIC,
            listOf(
                WriterRepo(CELTIC, labels.toList()),
                WriterRepo(ALICE, listOf(post("p1"), vote("v", POST_URI, "up"))),
                WriterRepo(
                    BOB,
                    listOf(comment("a", POST_URI), comment("b", cu("a")), comment("c", POST_URI)),
                ),
            ),
        ),
        unreadableWriters = emptyList(),
        truncated = false,
        handles = mapOf(ALICE to "alice.example.org"),
    )

    @Test
    fun listsPostsWithScoreCommentCountAndAuthor() {
        val row = snapshot().postRows().single()
        assertEquals("@alice.example.org", row.author)
        assertEquals(1, row.score)
        assertEquals(3, row.commentCount)
    }

    @Test
    fun saysWhatAPostAttachesThatIsNotShown() {
        fun row(embed: String) = CircleSnapshot(
            info = CircleInfo(CELTIC, "Test", null, null, "open"),
            forum = Forum.assemble(CELTIC, listOf(WriterRepo(ALICE, listOf(post("p1", ""","embed":$embed"""))))),
            unreadableWriters = emptyList(),
            truncated = false,
            handles = emptyMap(),
        ).postRows().single()

        val picture = """{"image":{"ref":{"${'$'}link":"bafy"},"mimeType":"image/png"},"alt":""}"""
        val pictures = row("""{"${'$'}type":"${Nsid.POST}#images","images":[$picture,$picture]}""")
        assertEquals(2 to false, pictures.imageCount to pictures.hasUnsupportedEmbed)
        val other = row("""{"${'$'}type":"x.y.z"}""")
        assertEquals(0 to true, other.imageCount to other.hasUnsupportedEmbed)
    }

    @Test
    fun flattensAThreadInReadingOrderWithDepth() {
        val rows = snapshot().threadRows(POST_URI)
        assertEquals(listOf("a" to 1, "b" to 2, "c" to 1), rows.map { it.text to it.depth })
        assertEquals(BOB, rows.first().author)
    }

    @Test
    fun keepsARemovedCommentsPlaceWithoutItsContent() {
        val snapshot = snapshot(hideA)
        val first = snapshot.threadRows(POST_URI).first { it.uri == cu("a") }
        assertNull(first.text)
        assertNull(first.author)
        assertEquals(2, snapshot.postRows().single().commentCount)
    }

    @Test
    fun givesNoThreadForARemovedPost() {
        val hidePost = record(Nsid.LABEL, "p", """{"uri":"$POST_URI","val":"!takedown","cts":"$WHEN"}""")
        val snapshot = snapshot(hidePost)
        assertTrue(snapshot.postRows().isEmpty())
        assertTrue(snapshot.threadRows(POST_URI).isEmpty())
    }
}
