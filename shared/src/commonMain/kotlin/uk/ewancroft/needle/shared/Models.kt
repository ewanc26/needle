package uk.ewancroft.needle.shared

import kotlin.time.Instant

data class StrongRef(val uri: String, val cid: String)

data class Image(val blobCid: String, val alt: String, val width: Int?, val height: Int?)

sealed interface Embed {
    data class Images(val images: List<Image>) : Embed
    data class Link(val uri: String, val title: String?, val description: String?) : Embed
    data class Article(
        val article: StrongRef,
        val uri: String,
        val title: String?,
        val description: String?,
    ) : Embed

    /** An embed this version does not model. Kept so the UI can say so. */
    data class Unsupported(val type: String) : Embed
}

data class Post(
    val uri: String,
    val cid: String,
    val authorDid: String,
    val title: String,
    val text: String,
    val facets: List<Facet>,
    /** `topic` first, then `topics`, without repeats. */
    val topics: List<String>,
    val embed: Embed?,
    /** Self-labels such as `porn` or `graphic-media`; clients cover pictures until asked. */
    val selfLabels: List<String>,
    val createdAt: Instant,
)

data class Comment(
    val uri: String,
    val cid: String,
    val authorDid: String,
    val rootUri: String,
    val parentUri: String,
    val text: String,
    val facets: List<Facet>,
    val images: List<Image>,
    val selfLabels: List<String>,
    val createdAt: Instant,
)

enum class VoteDirection { UP, DOWN }

data class Vote(
    /** The DID of the repo holding the vote, never anything read from its key. */
    val voterDid: String,
    val recordKey: String,
    val subjectUri: String,
    val direction: VoteDirection,
    val createdAt: Instant,
)

data class Topics(val names: List<String>, val readingList: String?)

/** How a circle presents itself, from its `org.atgrp.meta` space. */
data class CircleInfo(
    val did: String,
    val name: String?,
    val description: String?,
    val avatarCid: String?,
    /** `open`, `approval`, `invite`, or a value this version does not know. */
    val joinPolicy: String?,
)
