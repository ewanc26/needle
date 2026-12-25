package uk.ewancroft.needle.shared

import kotlin.time.Clock
import kotlin.time.Instant

/** Everything one member's repo holds in a circle's forum space. */
data class WriterRepo(val did: String, val records: List<RawRecord>)

data class ForumSnapshot(
    val circleDid: String,
    val topics: Topics?,
    val posts: List<Post>,
    val comments: List<Comment>,
    val votes: List<Vote>,
    /** URIs the circle has taken down or hidden. */
    val removed: Set<String>,
)

object Forum {
    internal val REMOVAL_LABELS = setOf("!takedown", "!hide")

    /**
     * Joins the members' repos into one circle. Records pointing outside this
     * circle are dropped, and topics and removals count only from the circle's
     * own repo. Removed posts are left out; removed comments stay listed in
     * [ForumSnapshot.removed] so that [ThreadBuilder] can keep their replies.
     * A removal is lifted by deleting its label record, or when its `exp` passes.
     */
    fun assemble(
        circleDid: String,
        repos: List<WriterRepo>,
        now: Instant = Clock.System.now(),
    ): ForumSnapshot {
        val posts = mutableMapOf<String, Post>()
        val comments = mutableMapOf<String, Comment>()
        val votes = mutableListOf<Vote>()
        val removed = mutableSetOf<String>()
        var topics: Topics? = null

        fun inCircle(uri: String, vararg collections: String): Boolean {
            val parsed = SpaceRecordUri.parse(uri) ?: return false
            return parsed.spaceDid == circleDid && parsed.spaceType == Nsid.FORUM_SPACE &&
                parsed.spaceKey == "self" && parsed.collection in collections
        }

        for (repo in repos) {
            if (!isDid(repo.did)) continue
            val fromCircle = repo.did == circleDid
            for (record in repo.records) {
                if (!isRecordKey(record.recordKey)) continue
                val uri = SpaceRecordUri
                    .forum(circleDid, repo.did, record.collection, record.recordKey).uri
                when (record.collection) {
                    Nsid.POST -> RecordDecoder.post(record, uri, repo.did)?.let { posts[uri] = it }
                    Nsid.COMMENT -> RecordDecoder.comment(record, uri, repo.did)
                        ?.takeIf {
                            inCircle(it.rootUri, Nsid.POST) &&
                                (it.parentUri == it.rootUri || inCircle(it.parentUri, Nsid.COMMENT))
                        }
                        ?.let { comments[uri] = it }
                    Nsid.VOTE -> RecordDecoder.vote(record, repo.did)
                        ?.takeIf { inCircle(it.subjectUri, Nsid.POST, Nsid.COMMENT) }
                        ?.let { votes += it }
                    Nsid.TOPICS -> if (fromCircle) RecordDecoder.topics(record)?.let { topics = it }
                    Nsid.LABEL -> if (fromCircle) removal(record, now)?.let { removed += it }
                }
            }
        }
        return ForumSnapshot(
            circleDid = circleDid,
            topics = topics,
            posts = posts.values.filter { it.uri !in removed }
                .sortedWith(compareByDescending<Post> { it.createdAt }.thenBy { it.uri }),
            comments = comments.values.toList(),
            votes = votes,
            removed = removed,
        )
    }

    /** The URI a `com.atproto.label.record` takes down at [now], if it does. */
    private fun removal(record: RawRecord, now: Instant): String? {
        val value = record.value["val"].asString()
        if (value !in REMOVAL_LABELS) return null
        val expires = record.value["exp"].asString()?.let { Instant.parseOrNull(it) }
        if (expires != null && expires <= now) return null
        return record.value["uri"].asString()
    }
}
