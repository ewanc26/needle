package uk.ewancroft.redthat.shared

import kotlinx.serialization.json.JsonElement

sealed interface FacetFeature {
    data class Link(val uri: String) : FacetFeature
    data class Mention(val did: String) : FacetFeature
    data class Tag(val tag: String) : FacetFeature
}

/** An `app.bsky.richtext.facet`. Offsets are UTF-8 bytes, not string indices. */
data class Facet(val byteStart: Int, val byteEnd: Int, val features: List<FacetFeature>)

/** A run of text and the features that apply to it. */
data class TextSegment(val text: String, val features: List<FacetFeature>)

object Facets {
    internal fun decode(value: JsonElement?, text: String): List<Facet> {
        val bytes = text.encodeToByteArray()
        return value.asArray().mapNotNull { element ->
            val facet = element.asObject() ?: return@mapNotNull null
            val index = facet["index"].asObject() ?: return@mapNotNull null
            val start = index["byteStart"].asInt() ?: return@mapNotNull null
            val end = index["byteEnd"].asInt() ?: return@mapNotNull null
            if (start < 0 || end <= start || end > bytes.size) return@mapNotNull null
            if (!bytes.isBoundary(start) || !bytes.isBoundary(end)) return@mapNotNull null
            val features = facet["features"].asArray().mapNotNull(::feature)
            if (features.isEmpty()) null else Facet(start, end, features)
        }.sortedBy { it.byteStart }
    }

    private fun feature(element: JsonElement): FacetFeature? {
        val feature = element.asObject() ?: return null
        return when (feature["\$type"].asString()) {
            "app.bsky.richtext.facet#link" -> feature["uri"].asString()
                ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
                ?.let(FacetFeature::Link)
            "app.bsky.richtext.facet#mention" -> feature["did"].asString()?.let(FacetFeature::Mention)
            "app.bsky.richtext.facet#tag" -> feature["tag"].asString()?.let(FacetFeature::Tag)
            else -> null
        }
    }

    /** Splits [text] for rendering. Overlapping facets after the first are skipped. */
    fun segments(text: String, facets: List<Facet>): List<TextSegment> {
        val bytes = text.encodeToByteArray()
        val segments = mutableListOf<TextSegment>()
        var cursor = 0
        for (facet in facets.sortedBy { it.byteStart }) {
            if (facet.byteStart < cursor || facet.byteEnd > bytes.size) continue
            if (facet.byteStart > cursor) {
                segments += TextSegment(bytes.decodeToString(cursor, facet.byteStart), emptyList())
            }
            segments += TextSegment(bytes.decodeToString(facet.byteStart, facet.byteEnd), facet.features)
            cursor = facet.byteEnd
        }
        if (cursor < bytes.size) {
            segments += TextSegment(bytes.decodeToString(cursor, bytes.size), emptyList())
        }
        return segments
    }

    private fun ByteArray.isBoundary(offset: Int) =
        offset == size || (this[offset].toInt() and 0xC0) != 0x80
}
