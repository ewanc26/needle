package uk.ewancroft.redthat.shared

enum class CommentSort { NEW, OLD, TOP }

data class ThreadNode(
    val uri: String,
    /** Null when the comment was removed or never arrived; its replies are kept. */
    val comment: Comment?,
    val score: Score,
    val replies: List<ThreadNode>,
)

object ThreadBuilder {
    /** Replies nested deeper than this are listed under the deepest level allowed. */
    const val MAX_DEPTH = 64

    /**
     * Builds the tree under [postUri]. A missing parent becomes a placeholder
     * directly under the post, since where it sat is unknown. A removed comment
     * keeps its place while it has replies and vanishes otherwise. Reply loops,
     * which records can express but no honest client writes, are cut.
     */
    fun build(
        postUri: String,
        comments: List<Comment>,
        scores: Map<String, Score> = emptyMap(),
        removed: Set<String> = emptySet(),
        sort: CommentSort = CommentSort.TOP,
    ): List<ThreadNode> {
        val byUri = comments.filter { it.rootUri == postUri }
            .sortedWith(compareBy<Comment> { it.createdAt }.thenBy { it.uri }.thenBy { it.cid })
            .associateBy { it.uri }
        val children = mutableMapOf<String, MutableList<String>>()
        for ((uri, parent) in cappedParents(postUri, byUri)) {
            children.getOrPut(parent) { mutableListOf() } += uri
        }

        val visited = mutableSetOf<String>()
        fun node(uri: String): ThreadNode? {
            if (!visited.add(uri)) return null
            val replies = children[uri].orEmpty().mapNotNull(::node)
            val comment = byUri[uri]?.takeIf { uri !in removed }
            if (comment == null && replies.isEmpty()) return null
            return ThreadNode(uri, comment, scores[uri] ?: Score(), replies.sortedWith(order(sort, byUri)))
        }

        val missing = children.keys.filter { it != postUri && it !in byUri }.sorted()
        val tops = (children[postUri].orEmpty() + missing).mapNotNull(::node).toMutableList()
        // Anything left is only reachable through a loop; surface it once.
        for (uri in byUri.keys) {
            if (uri !in visited) node(uri)?.let { tops += it }
        }
        return tops.sortedWith(order(sort, byUri))
    }

    // Records are untrusted: an endless chain of replies must not exhaust the
    // stack here or in a recursive view.
    private fun cappedParents(postUri: String, byUri: Map<String, Comment>): Map<String, String> {
        val depths = mutableMapOf<String, Int>()
        val parents = mutableMapOf<String, String>()
        for (start in byUri.keys) {
            val chain = mutableListOf<String>()
            val seen = mutableSetOf<String>()
            var uri = start
            while (uri != postUri && uri !in depths && uri in byUri && seen.add(uri)) {
                chain += uri
                uri = byUri.getValue(uri).parentUri
            }
            // Walk back down from the post, a known ancestor, a gap or a loop.
            var above = uri
            // A missing parent takes a level of its own, as a placeholder.
            var depth = depths[uri] ?: if (uri != postUri && uri !in byUri) 1 else 0
            for (child in chain.asReversed()) {
                var parent = above
                if (depth >= MAX_DEPTH) {
                    parent = parents.getValue(above)
                } else {
                    depth += 1
                }
                parents[child] = parent
                depths[child] = depth
                above = child
            }
        }
        return byUri.keys.associateWith { parents.getValue(it) }
    }

    // Missing parents have no date, so they sort after real comments in date orders.
    private fun order(sort: CommentSort, byUri: Map<String, Comment>): Comparator<ThreadNode> {
        val oldest = compareBy<ThreadNode, Comment?>(
            nullsLast(compareBy<Comment> { it.createdAt }),
        ) { byUri[it.uri] }.thenBy { it.uri }
        val newest = compareBy<ThreadNode, Comment?>(
            nullsLast(compareByDescending<Comment> { it.createdAt }),
        ) { byUri[it.uri] }.thenBy { it.uri }
        return when (sort) {
            CommentSort.OLD -> oldest
            CommentSort.NEW -> newest
            CommentSort.TOP -> compareByDescending<ThreadNode> { it.score.net }.then(oldest)
        }
    }
}
