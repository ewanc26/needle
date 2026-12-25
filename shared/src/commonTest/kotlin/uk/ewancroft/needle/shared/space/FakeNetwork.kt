package uk.ewancroft.needle.shared.space

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import uk.ewancroft.needle.shared.ALICE
import uk.ewancroft.needle.shared.BOB
import uk.ewancroft.needle.shared.CELTIC
import uk.ewancroft.needle.shared.Nsid
import uk.ewancroft.needle.shared.POST_URI
import uk.ewancroft.needle.shared.WHEN

internal const val HANDLE = "circle.example.com"

/** A made-up circle behind a mock engine. No request leaves the process. */
internal class FakeNetwork {
    val requests = mutableListOf<HttpRequestData>()
    val bodies = mutableListOf<String>()
    var closed = false
    var refuseFirstCredential = false
    var brokenWriters = setOf<String>()
    var missingRepos = setOf<String>()
    var circleIsWriter = false
    var circlePosts = false
    var impostors = setOf<String>()
    var handleInDocument = HANDLE
    var redirectWriters = false
    var plcHost = "plc.directory"
    var noWellKnown = false
    /** Writers whose forum holds posts with this much text each, listed a page at a time. */
    var longPosts = mapOf<String, List<Int>>()
    /** Pads any page of writers asked for with more than 50, past the response cap. */
    var longWriterPages = false
    /** A post the circle removes, in a label listed after all of its [longPosts]. */
    var removedLast: String? = null
    /** Repos whose long listing ignores the cursor, sending its first page and one cursor for ever. */
    var stuckCursor = setOf<String>()
    /** The empty last page of a long listing repeats the cursor it was asked with. */
    var echoesLastCursor = false
    /** Long listings end with an empty cursor, and take one to mean the start. */
    var emptyEndCursor = false
    /** A raw entry listed after everything else in a repo's long listing. */
    var lastEntry = mapOf<String, String>()
    /** Long listings turn between two cursors, sending their first page each time. */
    var cyclingCursor = setOf<String>()
    /** A raw entry added to the first page of writers. */
    var extraWriter: String? = null
    /** The writers listing sends its first page and cursor for ever. */
    var writersStuck = false
    /** Pads any page of long posts asked for with more than this, past the response cap. */
    var largestPage = 100
    private var issued = 0

    // One request at a time: writers are read in parallel, and these lists are not thread-safe.
    val client = HttpClient(MockEngine) {
        engine {
            dispatcher = Dispatchers.Default.limitedParallelism(1)
            addHandler { answer(it) }
        }
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun record(collection: String, rkey: String, value: String) =
        """{"collection":"$collection","rkey":"$rkey","cid":"c-$rkey","value":$value}"""

    private fun document(did: String, host: String, handle: String) =
        """{"id":"$did","alsoKnownAs":["at://$handle"],
            "service":[{"id":"#atproto_pds","serviceEndpoint":"https://$host"}]}"""

    private fun MockRequestHandleScope.answer(request: HttpRequestData): HttpResponseData {
        requests += request
        (request.body as? TextContent)?.let { bodies += it.text }
        val url = request.url
        val path = url.encodedPath.substringAfterLast('/')
        val repo = url.parameters["repo"]
        val space = url.parameters["space"].orEmpty()
        return when {
            path == "atproto-did" && noWellKnown -> respond("", HttpStatusCode.NotFound)
            path == "com.atproto.identity.resolveHandle" -> json("""{"did":"$CELTIC"}""")
            path == "atproto-did" -> when {
                url.host == HANDLE -> respond(CELTIC)
                url.host in impostors -> respond("did:plc:someoneelse")
                else -> respond("did:plc:${url.host.substringBefore('.')}")
            }
            url.host == plcHost -> {
                val did = path
                if (did == CELTIC) json(document(did, "groups.example.com", handleInDocument))
                else {
                    val name = did.substringAfterLast(':')
                    json(document(did, "$name.example.com", "$name.example.org"))
                }
            }
            path == "com.atproto.space.authorizeSpaceSync" -> if (closed) {
                json("""{"error":"DelegationTokenRequired"}""", HttpStatusCode.BadRequest)
            } else {
                json("""{"credential":"pass-${++issued}"}""")
            }
            refuseFirstCredential && request.headers["authorization"]!!.endsWith("pass-2") ->
                json("""{"error":"ExpiredCredential"}""", HttpStatusCode.Unauthorized)
            path == "com.atproto.space.listWriters" && redirectWriters ->
                respond("", HttpStatusCode.Found, headersOf(HttpHeaders.Location, "https://evil.example.com/"))
            path == "com.atproto.space.listWriters" && longWriterPages &&
                url.parameters["limit"]!!.toInt() > 50 -> json(" ".repeat(9 * 1024 * 1024))
            path == "com.atproto.space.listWriters" && writersStuck ->
                json("""{"repos":[{"repo":"$ALICE"}],"cursor":"one"}""")
            // Two pages, then a cursor with the last entries, as the real host does.
            path == "com.atproto.space.listWriters" -> when (url.parameters["cursor"]) {
                null -> {
                    val circle = if (circleIsWriter) ",{\"repo\":\"$CELTIC\"}" else ""
                    val extra = circle + extraWriter?.let { ",$it" }.orEmpty()
                    json("""{"repos":[{"repo":"$ALICE"}],"cursor":"one"}""".replace("}]", "}$extra]"))
                }
                "one" -> json(
                    """{"repos":[{"repo":"$BOB"},
                    {"repo":"did:plc:gone","${'$'}type":"x#repoRemoved"}],"cursor":"two"}""",
                )
                else -> json("""{"repos":[]}""")
            }
            repo in missingRepos -> json("""{"error":"RepoNotFound"}""", HttpStatusCode.BadRequest)
            repo in brokenWriters -> json("""{"error":"RepoDeactivated"}""", HttpStatusCode.BadRequest)
            space.endsWith("/org.atgrp.meta/self") -> json(
                """{"records":[${record(Nsid.GROUP_ABOUT, "self", """{"displayName":"Test circle"}""")},
                ${record(Nsid.GROUP_CONFIG, "self", """{"joinPolicy":"open"}""")}]}""",
            )
            repo in longPosts && url.parameters["limit"]!!.toInt() > largestPage ->
                json(" ".repeat(9 * 1024 * 1024))
            repo in longPosts -> {
                val sizes = longPosts.getValue(repo!!)
                val cycling = repo in cyclingCursor
                val stuck = cycling || repo in stuckCursor
                val from = if (stuck) 0 else url.parameters["cursor"]?.toIntOrNull() ?: 0
                val label = removedLast?.takeIf { repo == CELTIC }
                val last = lastEntry[repo]
                val count = sizes.size + (if (label == null) 0 else 1) + if (last == null) 0 else 1
                val to = minOf(from + url.parameters["limit"]!!.toInt(), count)
                val records = (from until to).joinToString(",") {
                    if (it == sizes.size && label != null) {
                        return@joinToString record(Nsid.LABEL, "removal", """{"uri":"$label","val":"!takedown"}""")
                    }
                    if (it >= sizes.size) return@joinToString last!!
                    val text = "a".repeat(sizes[it])
                    record(Nsid.POST, "long$it", """{"title":"Long","text":"$text","createdAt":"$WHEN"}""")
                }
                val turn = if (url.parameters["cursor"] == "a") "b" else "a"
                val next = if (cycling) turn else if (emptyEndCursor && to == count) "" else if (to > from) "$to" else url.parameters["cursor"].takeIf { echoesLastCursor }
                val cursor = next?.let { ",\"cursor\":\"$it\"" }.orEmpty()
                json("""{"records":[$records]$cursor}""")
            }
            repo == ALICE -> json(
                """{"records":[${record(Nsid.POST, "p1", """{"title":"Halò","createdAt":"$WHEN"}""")}]}""",
            )
            repo == BOB -> json(
                """{"records":[${record(Nsid.VOTE, "v", """{"direction":"up","createdAt":"$WHEN",
                "subject":{"uri":"$POST_URI","cid":"c"}}""")}]}""",
            )
            repo == CELTIC && circlePosts -> json(
                """{"records":[${record(Nsid.POST, "c1", """{"title":"Notice","createdAt":"$WHEN"}""")}]}""",
            )
            repo == CELTIC -> json("""{"error":"RepoNotFound"}""", HttpStatusCode.BadRequest)
            else -> json("{}", HttpStatusCode.NotFound)
        }
    }
}
