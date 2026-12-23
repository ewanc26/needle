package uk.ewancroft.needle.shared.space

import uk.ewancroft.needle.shared.CommentSort
import uk.ewancroft.needle.shared.Embed
import uk.ewancroft.needle.shared.Post
import uk.ewancroft.needle.shared.Score
import uk.ewancroft.needle.shared.ThreadBuilder
import uk.ewancroft.needle.shared.ThreadNode
import uk.ewancroft.needle.shared.VoteTally

/** A post as either app lists it. */
data class PostRow(
    val uri: String,
    val author: String,
    val title: String,
    val text: String,
    val linkUri: String?,
    val imageCount: Int,
    /** True if the post attaches something this version cannot show. */
    val hasUnsupportedEmbed: Boolean,
    val topics: List<String>,
    val score: Int,
    val commentCount: Int,
    val createdAtMillis: Long,
    /** Self-labels, to be shown before anything they describe. */
    val labels: List<String>,
)

/** One comment in a thread, already in reading order. */
data class ThreadRow(
    val uri: String,
    /** 1 for a reply to the post. */
    val depth: Int,
    /** Null, with [text], when the comment was removed or never arrived. */
    val author: String?,
    val text: String?,
    val score: Int,
    val createdAtMillis: Long?,
    val imageCount: Int,
    val labels: List<String>,
)

/** A verified handle, or the DID when there is none. */
fun CircleSnapshot.authorName(did: String): String = handles[did]?.let { "@$it" } ?: did

/** Newest first. */
fun CircleSnapshot.postRows(): List<PostRow> {
    val scores = VoteTally.tally(forum.votes)
    val counts = forum.comments.filter { it.uri !in forum.removed }.groupingBy { it.rootUri }.eachCount()
    return forum.posts.map { row(it, scores, counts[it.uri] ?: 0) }
}

private fun CircleSnapshot.row(post: Post, scores: Map<String, Score>, comments: Int) = PostRow(
    uri = post.uri,
    author = authorName(post.authorDid),
    title = post.title,
    text = post.text,
    linkUri = when (val embed = post.embed) {
        is Embed.Link -> embed.uri
        is Embed.Article -> embed.uri
        else -> null
    },
    imageCount = (post.embed as? Embed.Images)?.images?.size ?: 0,
    hasUnsupportedEmbed = post.embed is Embed.Unsupported,
    topics = post.topics,
    score = scores[post.uri]?.net ?: 0,
    commentCount = comments,
    createdAtMillis = post.createdAt.toEpochMilliseconds(),
    labels = post.selfLabels,
)

fun CircleSnapshot.threadRows(postUri: String, sort: CommentSort = CommentSort.TOP): List<ThreadRow> {
    // A post that is absent or removed has no thread to show.
    if (forum.posts.none { it.uri == postUri }) return emptyList()
    val tree = ThreadBuilder.build(
        postUri, forum.comments, VoteTally.tally(forum.votes), forum.removed, sort,
    )
    val rows = mutableListOf<ThreadRow>()
    fun add(node: ThreadNode, depth: Int) {
        val comment = node.comment
        rows += ThreadRow(
            uri = node.uri,
            depth = depth,
            author = comment?.let { authorName(it.authorDid) },
            text = comment?.text,
            score = node.score.net,
            createdAtMillis = comment?.createdAt?.toEpochMilliseconds(),
            imageCount = comment?.images?.size ?: 0,
            labels = comment?.selfLabels.orEmpty(),
        )
        node.replies.forEach { add(it, depth + 1) }
    }
    tree.forEach { add(it, 1) }
    return rows
}
