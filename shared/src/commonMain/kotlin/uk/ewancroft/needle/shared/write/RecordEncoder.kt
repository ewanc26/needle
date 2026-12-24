package uk.ewancroft.needle.shared.write

import kotlin.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.StrongRef
import uk.ewancroft.needle.shared.VoteDirection

/**
 * Builds the records Needle writes, within the `at.redth.forum` lexicon limits.
 * Text only: facets, embeds, languages and self-labels are not written yet.
 */
internal object RecordEncoder {
    fun post(title: String, text: String, topics: List<String>, createdAt: Instant): JsonObject {
        require(title.isNotBlank()) { "a post needs a title" }
        limit("title", title, characters = 300, bytes = 3_000)
        limit("text", text, characters = 40_000, bytes = 400_000)
        val names = topics.distinct()
        require(names.size <= 10) { "a post takes at most 10 topics" }
        names.forEach {
            require(it.isNotBlank()) { "a topic needs a name" }
            limit("topic", it, characters = 64, bytes = 640)
        }
        return record(Nsid.POST, createdAt) {
            put("title", title)
            put("text", text)
            if (names.isNotEmpty()) {
                // Apps that only look at `topic` take the first.
                put("topic", names.first())
                putJsonArray("topics") { names.forEach { add(it) } }
            }
        }
    }

    fun comment(text: String, root: StrongRef, parent: StrongRef, createdAt: Instant): JsonObject {
        require(text.isNotBlank()) { "a comment needs some text" }
        limit("text", text, characters = 10_000, bytes = 100_000)
        return record(Nsid.COMMENT, createdAt) {
            put("text", text)
            putJsonObject("reply") {
                putJsonObject("root") { ref(root) }
                putJsonObject("parent") { ref(parent) }
            }
        }
    }

    fun vote(subject: StrongRef, direction: VoteDirection, createdAt: Instant): JsonObject =
        record(Nsid.VOTE, createdAt) {
            putJsonObject("subject") { ref(subject) }
            put("direction", if (direction == VoteDirection.UP) "up" else "down")
        }

    private fun record(
        type: String,
        createdAt: Instant,
        fields: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit,
    ) = buildJsonObject {
        put("\$type", type)
        fields()
        put("createdAt", createdAt.toString())
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.ref(ref: StrongRef) {
        put("uri", ref.uri)
        put("cid", ref.cid)
    }

    // The lexicon counts graphemes, which common Kotlin cannot. Code points are
    // never fewer, so this may refuse emoji-heavy text a server would take, but
    // never lets through text that is too long.
    private fun limit(field: String, value: String, characters: Int, bytes: Int) {
        val codePoints = value.count { !it.isLowSurrogate() }
        require(codePoints <= characters && value.encodeToByteArray().size <= bytes) {
            "$field is too long"
        }
    }
}
