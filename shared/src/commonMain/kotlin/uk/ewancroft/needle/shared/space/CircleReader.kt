package uk.ewancroft.needle.shared.space

import io.ktor.client.HttpClient
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import uk.ewancroft.needle.shared.CircleInfo
import uk.ewancroft.needle.shared.Forum
import uk.ewancroft.needle.shared.ForumSnapshot
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.RawRecord
import uk.ewancroft.needle.shared.RecordDecoder
import uk.ewancroft.needle.shared.WriterRepo
import uk.ewancroft.needle.shared.asText

data class CircleSnapshot(
    val info: CircleInfo,
    val forum: ForumSnapshot,
    /** Writers whose records could not be fetched, so the view is missing them. */
    val unreadableWriters: List<String>,
    /** True if part of the circle is missing: a limit, a repeated cursor or an unreadable entry. */
    val truncated: Boolean,
    /** Authors' handles by DID, for those whose handle leads back to them. */
    val handles: Map<String, String>,
)

/**
 * Reads a public circle straight from the protocol: no account, no appview and
 * no writes. Closed circles need a signed-in reader, which is not built.
 *
 * Records are taken from each writer's PDS over TLS; repo commits are not
 * verified.
 */
class CircleReader internal constructor(
    client: HttpClient,
    endpoints: Endpoints = Endpoints.PRODUCTION,
    /** The circle's own records are the ones asked for, and hold its removals, so get more room. */
    private val circleBytes: Long = 128L * 1024 * 1024,
) {
    constructor() : this(HttpClient())

    private val http = client.hardened()
    private val identity = Identity(http, endpoints)

    fun close() = http.close()

    /** A label that may be a removal Needle cannot apply. */
    private fun RawRecord.isGarbledLabel(): Boolean {
        if (collection != Nsid.LABEL) return false
        val label = value["val"].asText() ?: return true
        return label in Forum.REMOVAL_LABELS && value["uri"].asText() == null
    }

    @Throws(SpaceReadException::class, CancellationException::class)
    suspend fun read(handle: String): CircleSnapshot = withContext(Dispatchers.Default) {
        load(handle)
    }

    private suspend fun load(handle: String): CircleSnapshot {
        val circle = identity.resolveHandle(handle)
        fun session(type: String) =
            SpaceSession(http, circle.pds, circle.did, "at:space/${circle.did}/$type/self")

        // The group writes its own profile, so only its repo is read here.
        val meta = session(Nsid.GROUP_META_SPACE).records(circle.did, circle.pds)

        val forum = session(Nsid.FORUM_SPACE)
        val writers = forum.writers()
        val limit = Semaphore(6)
        var truncated = meta.truncated || writers.truncated
        // The circle was resolved by handle, and may itself be an author.
        val accounts = mutableMapOf(circle.did to circle)
        val accountsLock = Mutex()
        val results = coroutineScope {
            (writers.items + circle.did).distinct().map { did ->
                async {
                    limit.withPermit {
                        did to try {
                            val pds = if (did == circle.did) {
                                circle.pds
                            } else {
                                identity.account(did)
                                    .also { accountsLock.withLock { accounts[did] = it } }
                                    .pds
                            }
                            if (did == circle.did) {
                                forum.records(did, pds, circleBytes)
                            } else {
                                forum.records(did, pds)
                            }
                        } catch (e: SpaceReadException) {
                            // A group that has written nothing has no repo to list. A listed
                            // writer's missing repo is content we do not have.
                            Listing<RawRecord>(emptyList(), false).takeIf {
                                e.code == "RepoNotFound" && did == circle.did && did !in writers.items
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        // Without the group's repo its removals are unknown, so show nothing.
        if (results.any { it.first == circle.did && it.second == null }) {
            throw SpaceReadException("could not read the circle's own records")
        }
        // A partial listing may be missing removals, so this shows nothing either.
        // A label that cannot be understood may be a removal too.
        if (results.any { (did, listing) ->
                did == circle.did && listing != null &&
                    (listing.truncated || listing.items.any { it.isGarbledLabel() })
            }
        ) {
            throw SpaceReadException("could not read all of the circle's own records")
        }
        truncated = truncated || results.any { it.second?.truncated == true }
        val repos = results.mapNotNull { (did, listing) -> listing?.let { WriterRepo(did, it.items) } }
        val assembled = Forum.assemble(circle.did, repos)
        val authors = (assembled.posts.map { it.authorDid } + assembled.comments.map { it.authorDid })
            .toSet()
        val handles = coroutineScope {
            authors.mapNotNull { accounts[it] }.map { account ->
                async { limit.withPermit { account.did to identity.verifiedHandle(account) } }
            }.awaitAll()
        }.mapNotNull { (did, name) -> name?.let { did to it } }.toMap()
        return CircleSnapshot(
            info = RecordDecoder.circleInfo(circle.did, meta.items),
            forum = assembled,
            handles = handles,
            unreadableWriters = results.filter { it.second == null }.map { it.first },
            truncated = truncated,
        )
    }
}
