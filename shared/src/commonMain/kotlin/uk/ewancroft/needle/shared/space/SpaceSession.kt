package uk.ewancroft.needle.shared.space

import io.ktor.client.HttpClient
import io.ktor.http.encodeURLParameter
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import uk.ewancroft.needle.shared.RawRecord
import uk.ewancroft.needle.shared.asArray
import uk.ewancroft.needle.shared.asObject
import uk.ewancroft.needle.shared.asText
import uk.ewancroft.needle.shared.isNsid
import uk.ewancroft.needle.shared.isRecordKey

private const val PAGE_SIZE = 100
private const val MAX_WRITERS = 2000
private const val MAX_RECORDS_PER_WRITER = 5000
private const val MIB = 1024 * 1024
/** Accepted pages one listing may add up to, so that no writer can fill a phone's memory. */
private const val MAX_BYTES_PER_LISTING = 32L * MIB
/** A page under this is small enough to ask for twice as many next time. */
private const val SMALL_PAGE = 2 * MIB
/**
 * Each rejected page is 8 MiB downloaded for nothing, and reaching a single record
 * takes six. A listing earns one more for each MiB it has really read.
 */
private const val MAX_REJECTED_PAGES = 16

/** [truncated] is true if something may be missing: it stopped early, or skipped an entry. */
internal data class Listing<T>(val items: List<T>, val truncated: Boolean)

/**
 * Anonymous, read-only access to one public space (proposal 0016). No delegation
 * token is sent, so this works only where the space has `publicRead`.
 */
internal class SpaceSession(
    private val http: HttpClient,
    private val host: String,
    private val spaceDid: String,
    private val space: String,
) {
    private class Pass(val credential: String, val key: SpaceKey, val issued: TimeSource.Monotonic.ValueTimeMark)

    private val lock = Mutex()
    private var pass: Pass? = null

    // Credentials last ten minutes by default. Renew early, or when one is refused.
    private suspend fun pass(refused: Pass? = null): Pass = lock.withLock {
        pass?.takeIf { it !== refused && it.issued.elapsedNow() < 8.minutes } ?: run {
            // Swift only catches declared exceptions, so a platform failure is wrapped.
            val key = try {
                newSpaceKey()
            } catch (e: IllegalStateException) {
                throw SpaceReadException("could not make a signing key: ${e.message}")
            }
            // No `notify`: that would register this device for write notifications.
            val body = buildJsonObject {
                put("space", space)
                put("credentialKey", p256DidKey(key.publicPoint))
            }
            val issued = TimeSource.Monotonic.markNow()
            val credential = http.fetchObject(
                "$host/xrpc/com.atproto.space.authorizeSpaceSync",
                jsonBody = body.toString(),
            )["credential"].asText() ?: throw SpaceReadException("no credential in the answer")
            Pass(credential, key, issued).also { pass = it }
        }
    }

    private suspend fun query(
        server: String,
        method: String,
        audience: String,
        parameters: Map<String, String?>,
        received: (bytes: Int) -> Unit,
    ): JsonObject {
        val query = (mapOf("space" to space) + parameters).entries
            .filter { it.value != null }
            .joinToString("&") { "${it.key}=${it.value!!.encodeURLParameter()}" }
        val url = "$server/xrpc/com.atproto.space.$method?$query"
        suspend fun send(with: Pass) =
            http.fetchObject(url, credentialHeaders(with.credential, audience, with.key), received = received)
        val current = pass()
        return try {
            send(current)
        } catch (e: SpaceReadException) {
            if (e.status != 401) throw e
            send(pass(refused = current))
        }
    }

    private suspend fun <T> pages(
        limit: Int,
        field: String,
        maxBytes: Long = MAX_BYTES_PER_LISTING,
        fetch: suspend (cursor: String?, size: Int, received: (Int) -> Unit) -> JsonObject,
        /** Entries that rightly give nothing. */
        ignore: (JsonObject) -> Boolean = { false },
        decode: (JsonObject) -> T?,
    ): Listing<T> {
        val items = mutableListOf<T>()
        val seen = mutableSetOf<String>()
        var cursor: String? = null
        var read = 0
        var size = PAGE_SIZE
        var bytes = 0L
        var spent = false
        var rejected = 0
        // Until this many are read, the long records behind a rejection may be ahead.
        var holdUntil = 0
        // Set by an entry that could not be read, which might have been a removal.
        var skipped = false
        fun cutShort() = Listing(items.take(limit), truncated = true)
        fun end() = Listing<T>(items, truncated = skipped)
        while (true) {
            // Long records can make a page too big to accept, so ask for fewer
            // from the same place, and for more again once past them.
            var pageBytes = 0
            val page = try {
                fetch(cursor, size) { pageBytes = it }
            } catch (e: SpaceReadException) {
                // Only checking for more, so what has been read is still good.
                if (spent) return cutShort()
                if (e !is OversizedResponse || size == 1) throw e
                if (++rejected > MAX_REJECTED_PAGES + bytes / MIB) return cutShort()
                holdUntil = read + size
                size /= 2
                continue
            }
            val entries = page[field].asArray()
            // At a limit, one more was asked for, to see if any are left.
            if (spent) return if (entries.isEmpty()) end() else cutShort()
            bytes += pageBytes
            read += entries.size
            for (entry in entries) {
                val fields = entry.asObject()
                if (fields != null && ignore(fields)) continue
                val item = fields?.let(decode)
                if (item == null) skipped = true else items += item
            }
            cursor = page["cursor"].asText()
            // The space host returns a cursor even with its last entries.
            if (cursor.isNullOrEmpty() || entries.isEmpty()) return end()
            // Entries with a cursor already followed: the rest cannot be reached.
            if (!seen.add(cursor)) return cutShort()
            if (read > limit) return cutShort()
            if (read >= holdUntil && pageBytes < SMALL_PAGE) size = minOf(size * 2, PAGE_SIZE)
            if (read == limit || bytes >= maxBytes) {
                spent = true
                size = 1
            }
        }
    }

    /** The DIDs holding data in the space. */
    suspend fun writers(): Listing<String> = pages(
        limit = MAX_WRITERS,
        field = "repos",
        fetch = { cursor, size, received ->
            query(host, "listWriters", spaceDid, mapOf("limit" to "$size", "cursor" to cursor), received)
        },
        ignore = { it["\$type"].asText()?.endsWith("#repoRemoved") == true },
        decode = { it["repo"].asText() },
    )

    /** One writer's records, from that writer's own PDS. */
    suspend fun records(
        writerDid: String,
        writerPds: String,
        maxBytes: Long = MAX_BYTES_PER_LISTING,
    ): Listing<RawRecord> = pages(
        limit = MAX_RECORDS_PER_WRITER,
        field = "records",
        maxBytes = maxBytes,
        fetch = { cursor, size, received ->
            query(
                writerPds, "listRecords", writerDid,
                mapOf("repo" to writerDid, "limit" to "$size", "cursor" to cursor),
                received,
            )
        },
        decode = { record ->
            val value = record["value"].asObject()
            val collection = record["collection"].asText()
            val rkey = record["rkey"].asText()
            val cid = record["cid"].asText()
            if (value == null || collection == null || !isNsid(collection) ||
                rkey == null || !isRecordKey(rkey) || cid == null
            ) {
                null
            } else {
                RawRecord(collection, rkey, cid, value)
            }
        },
    )
}
