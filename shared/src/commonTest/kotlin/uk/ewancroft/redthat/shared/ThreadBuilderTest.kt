package uk.ewancroft.redthat.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadBuilderTest {
    private fun c(rkey: String, parent: String = POST_URI, root: String = POST_URI, at: String = WHEN) =
        RecordDecoder.comment(comment(rkey, parent, root, at), cu(rkey), BOB)!!

    private fun cu(rkey: String) = uri(BOB, Nsid.COMMENT, rkey)

    private fun shape(nodes: List<ThreadNode>): String = nodes.joinToString(" ") { node ->
        val name = node.comment?.text ?: "_"
        if (node.replies.isEmpty()) name else "$name(${shape(node.replies)})"
    }

    private fun all(nodes: List<ThreadNode>): List<ThreadNode> = nodes + nodes.flatMap { all(it.replies) }

    @Test
    fun nestsRepliesWhateverOrderTheyArriveIn() {
        val comments = listOf(c("b", cu("a")), c("a"), c("d", cu("b")))
        assertEquals("a(b(d))", shape(ThreadBuilder.build(POST_URI, comments)))
        assertEquals("a(b(d))", shape(ThreadBuilder.build(POST_URI, comments.reversed())))
    }

    @Test
    fun keepsRepliesToAMissingParentUnderAPlaceholder() {
        val tree = ThreadBuilder.build(POST_URI, listOf(c("b", cu("gone"))))
        assertEquals("_(b)", shape(tree))
    }

    @Test
    fun keepsARemovedCommentOnlyWhileItHasReplies() {
        val comments = listOf(c("a"), c("b", cu("a")), c("x"))
        val tree = ThreadBuilder.build(POST_URI, comments, removed = setOf(cu("a"), cu("x")))
        assertEquals("_(b)", shape(tree))
    }

    @Test
    fun cutsALoopAndShowsEachCommentOnce() {
        val comments = listOf(c("a", cu("b")), c("b", cu("a")), c("s", cu("s")))
        val shown = all(ThreadBuilder.build(POST_URI, comments)).map { it.uri }
        assertEquals(listOf(cu("a"), cu("b"), cu("s")), shown.sorted())
    }

    @Test
    fun showsADuplicatedCommentOnce() {
        assertEquals("a", shape(ThreadBuilder.build(POST_URI, listOf(c("a"), c("a")))))
    }

    @Test
    fun leavesOutOtherPostsComments() {
        val other = uri(ALICE, Nsid.POST, "p2")
        val comments = listOf(c("a", other, root = other), c("b", cu("a")))
        assertEquals("_(b)", shape(ThreadBuilder.build(POST_URI, comments)))
    }

    @Test
    fun sortsByDateOrScore() {
        val comments = listOf(c("a", at = "2026-12-01T10:00:00Z"), c("b", at = "2026-12-02T10:00:00Z"))
        val scores = mapOf(cu("b") to Score(ups = 2))
        assertEquals("a b", shape(ThreadBuilder.build(POST_URI, comments, scores, sort = CommentSort.OLD)))
        assertEquals("b a", shape(ThreadBuilder.build(POST_URI, comments, scores, sort = CommentSort.NEW)))
        assertEquals("b a", shape(ThreadBuilder.build(POST_URI, comments, scores, sort = CommentSort.TOP)))
    }

    @Test
    fun capsTheDepthOfAVeryLongChainWithoutLosingComments() {
        val chain = (0 until 5000).map { c("n$it", if (it == 0) POST_URI else cu("n${it - 1}")) }
        var level = ThreadBuilder.build(POST_URI, chain)
        var depth = 0
        var shown = 0
        while (level.isNotEmpty()) {
            depth++
            shown += level.size
            level = level.flatMap { it.replies }
        }
        assertEquals(ThreadBuilder.MAX_DEPTH, depth)
        assertTrue(shown == 5000, "shown $shown")
    }
}
