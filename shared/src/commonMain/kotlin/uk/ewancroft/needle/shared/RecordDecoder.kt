package uk.ewancroft.needle.shared

import kotlin.time.Instant
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** One record as a space or repo listing returns it, before its value is understood. */
data class RawRecord(
    val collection: String,
    val recordKey: String,
    val cid: String,
    val value: JsonObject,
) {
    companion object {
        /** For Swift and tests: returns null if [json] is not a JSON object. */
        fun fromJson(collection: String, recordKey: String, cid: String, json: String): RawRecord? {
            val value = try {
                Json.parseToJsonElement(json).asObject()
            } catch (_: SerializationException) {
                null
            }
            return value?.let { RawRecord(collection, recordKey, cid, it) }
        }
    }
}

/**
 * Tolerant decoding: a record missing something the lexicon requires yields null,
 * and an unknown or malformed optional part is dropped without losing the record.
 * Length limits are not enforced here; they matter when writing, where
 * `write/RecordEncoder` checks them.
 */
object RecordDecoder {
    private const val MAX_POST_IMAGES = 8

    // The comment lexicon allows eight by reference but says "at most four".
    private const val MAX_COMMENT_IMAGES = 4

    fun post(record: RawRecord, uri: String, authorDid: String): Post? {
        val value = record.value
        val title = value["title"].asString()?.takeIf { it.isNotBlank() } ?: return null
        val createdAt = instant(value["createdAt"]) ?: return null
        val text = value["text"].asString().orEmpty()
        return Post(
            uri = uri,
            cid = record.cid,
            authorDid = authorDid,
            title = title,
            text = text,
            facets = Facets.decode(value["facets"], text),
            topics = (listOfNotNull(value["topic"].asString()) +
                value["topics"].asArray().mapNotNull { it.asString() })
                .filter { it.isNotBlank() }
                .distinct(),
            embed = embed(value["embed"]),
            selfLabels = selfLabels(value["labels"]),
            createdAt = createdAt,
        )
    }

    fun comment(record: RawRecord, uri: String, authorDid: String): Comment? {
        val value = record.value
        val reply = value["reply"].asObject() ?: return null
        val root = strongRef(reply["root"]) ?: return null
        val parent = strongRef(reply["parent"]) ?: return null
        val text = value["text"].asString() ?: return null
        val createdAt = instant(value["createdAt"]) ?: return null
        val images = (embed(value["embed"]) as? Embed.Images)?.images.orEmpty()
            .take(MAX_COMMENT_IMAGES)
        if (text.isEmpty() && images.isEmpty()) return null
        return Comment(
            uri = uri,
            cid = record.cid,
            authorDid = authorDid,
            rootUri = root.uri,
            parentUri = parent.uri,
            text = text,
            facets = Facets.decode(value["facets"], text),
            images = images,
            selfLabels = selfLabels(value["labels"]),
            createdAt = createdAt,
        )
    }

    fun vote(record: RawRecord, voterDid: String): Vote? {
        val value = record.value
        val subject = strongRef(value["subject"]) ?: return null
        val direction = when (value["direction"].asString()) {
            "up" -> VoteDirection.UP
            "down" -> VoteDirection.DOWN
            else -> return null
        }
        val createdAt = instant(value["createdAt"]) ?: return null
        return Vote(voterDid, record.recordKey, subject.uri, direction, createdAt)
    }

    fun topics(record: RawRecord): Topics? {
        if (record.recordKey != "self" || instant(record.value["createdAt"]) == null) return null
        val names = record.value["topics"].asArray()
            .mapNotNull { it.asObject()?.get("name").asString()?.takeIf(String::isNotBlank) }
            .distinct()
            .take(50)
        val readingList = record.value["readingList"].asString()?.takeIf { AtUri.parse(it) != null }
        return Topics(names, readingList)
    }

    fun circleInfo(circleDid: String, records: List<RawRecord>): CircleInfo {
        fun own(collection: String) =
            records.firstOrNull { it.collection == collection && it.recordKey == "self" }?.value
        val about = own(Nsid.GROUP_ABOUT)
        return CircleInfo(
            did = circleDid,
            name = about?.get("displayName").asString()?.takeIf(String::isNotBlank),
            description = about?.get("description").asString(),
            avatarCid = about?.get("avatar").asObject()?.get("ref").asObject()?.get("\$link").asString(),
            joinPolicy = own(Nsid.GROUP_CONFIG)?.get("joinPolicy").asString(),
        )
    }

    private fun instant(value: JsonElement?): Instant? =
        value.asString()?.let { Instant.parseOrNull(it) }

    private fun strongRef(value: JsonElement?): StrongRef? {
        val ref = value.asObject() ?: return null
        val uri = ref["uri"].asString() ?: return null
        val cid = ref["cid"].asString() ?: return null
        return StrongRef(uri, cid)
    }

    private fun selfLabels(value: JsonElement?): List<String> =
        value.asObject()?.get("values").asArray().mapNotNull { it.asObject()?.get("val").asString() }

    private fun embed(value: JsonElement?): Embed? {
        val embed = value.asObject() ?: return null
        val type = embed["\$type"].asString() ?: return null
        val unsupported = Embed.Unsupported(type)
        return when (type) {
            "${Nsid.POST}#images" -> {
                val images = embed["images"].asArray().mapNotNull(::image).take(MAX_POST_IMAGES)
                if (images.isEmpty()) unsupported else Embed.Images(images)
            }
            "${Nsid.POST}#link" -> webUri(embed["uri"])?.let {
                Embed.Link(it, embed["title"].asString(), embed["description"].asString())
            } ?: unsupported
            "${Nsid.POST}#article" -> {
                val article = strongRef(embed["article"])
                val uri = webUri(embed["uri"])
                if (article == null || uri == null) {
                    unsupported
                } else {
                    Embed.Article(article, uri, embed["title"].asString(), embed["description"].asString())
                }
            }
            else -> unsupported
        }
    }

    // Record values are untrusted: never hand a UI a javascript: or file: link.
    private fun webUri(value: JsonElement?): String? =
        value.asString()?.takeIf { it.startsWith("https://") || it.startsWith("http://") }

    private fun image(value: JsonElement): Image? {
        val image = value.asObject() ?: return null
        val cid = image["image"].asObject()?.get("ref").asObject()?.get("\$link").asString()
            ?: return null
        val ratio = image["aspectRatio"].asObject()
        val width = ratio?.get("width").asInt()?.takeIf { it >= 1 }
        val height = ratio?.get("height").asInt()?.takeIf { it >= 1 }
        val whole = width != null && height != null
        return Image(cid, image["alt"].asString().orEmpty(), width.takeIf { whole }, height.takeIf { whole })
    }
}
