package uk.ewancroft.needle.shared.space

import kotlinx.coroutines.runBlocking

private val REFERENCE_CIRCLES = arrayOf("celtic-languages.redth.at", "news.redth.at")

/**
 * A manual check against real public circles, read-only and anonymous. Prints
 * counts, never anyone's posts. Run with `./gradlew :shared:readCircle`.
 */
fun main(args: Array<String>) = runBlocking {
    val reader = CircleReader()
    for (handle in args.ifEmpty { REFERENCE_CIRCLES }) {
        val snapshot = reader.read(handle)
        println(
            "$handle: \"${snapshot.info.name}\" join=${snapshot.info.joinPolicy} " +
                "topics=${snapshot.forum.topics?.names?.size ?: 0} posts=${snapshot.forum.posts.size} " +
                "comments=${snapshot.forum.comments.size} votes=${snapshot.forum.votes.size} " +
                "removed=${snapshot.forum.removed.size} " +
                "unreadable=${snapshot.unreadableWriters.size} truncated=${snapshot.truncated}",
        )
    }
}
