package uk.ewancroft.needle.shared.space

import io.ktor.client.HttpClient
import io.ktor.http.URLProtocol
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter
import uk.ewancroft.needle.shared.asArray
import uk.ewancroft.needle.shared.asObject
import uk.ewancroft.needle.shared.asText
import uk.ewancroft.needle.shared.isDid

private val HOSTNAME = Regex("([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]([a-z0-9-]*[a-z0-9])?")

/** A public DNS name: no IP literals, single labels or local-only suffixes. */
internal fun isPublicHost(host: String): Boolean {
    val name = host.lowercase()
    return name.length <= 253 && HOSTNAME.matches(name) &&
        listOf(".local", ".localhost", ".internal", ".arpa").none(name::endsWith)
}

/** An https origin on a public host, or null. DID documents are untrusted input. */
internal fun safeOrigin(endpoint: String): String? {
    val url = runCatching { Url(endpoint) }.getOrNull() ?: return null
    val plain = url.protocol == URLProtocol.HTTPS && url.user == null && url.password == null &&
        url.encodedPath.trim('/').isEmpty() && url.parameters.isEmpty() && url.fragment.isEmpty()
    if (!plain || !isPublicHost(url.host)) return null
    return if (url.port == 443) "https://${url.host}" else "https://${url.host}:${url.port}"
}

internal data class Account(val did: String, val pds: String, val handles: List<String>)

internal class Identity(private val http: HttpClient, private val endpoints: Endpoints) {
    suspend fun account(did: String): Account {
        val url = when {
            !isDid(did) -> null
            did.startsWith("did:plc:") -> "${endpoints.plcDirectory}/$did"
            did.startsWith("did:web:") -> did.removePrefix("did:web:")
                .takeIf(::isPublicHost)?.let { "https://$it/.well-known/did.json" }
            else -> null
        } ?: throw SpaceReadException("unsupported DID")
        val document = http.fetchObject(url)
        if (document["id"].asText() != did) throw SpaceReadException("DID document is for another DID")
        val pds = document["service"].asArray().mapNotNull { it.asObject() }
            .firstOrNull { it["id"].asText()?.substringAfter('#') == "atproto_pds" }
            ?.get("serviceEndpoint").asText()?.let(::safeOrigin)
            ?: throw SpaceReadException("DID document has no usable PDS")
        val handles = document["alsoKnownAs"].asArray()
            .mapNotNull { it.asText()?.removePrefix("at://")?.lowercase() }
        return Account(did, pds, handles)
    }

    /** The DID for [handle], checked against the DID document's own claim to it. */
    suspend fun resolveHandle(handle: String): Account {
        val name = handle.trim().removePrefix("@").lowercase()
        val account = account(didFor(name))
        if (name !in account.handles) throw SpaceReadException("handle and DID do not agree")
        return account
    }

    /** The account's handle, only if that handle leads back to it. */
    suspend fun verifiedHandle(account: Account): String? {
        val claimed = account.handles.firstOrNull() ?: return null
        return runCatchingRead { claimed.takeIf { didFor(it) == account.did } }
    }

    private suspend fun didFor(name: String): String {
        if (!isPublicHost(name)) throw SpaceReadException("not a handle")
        return runCatchingRead { http.fetchText("https://$name/.well-known/atproto-did").trim() }
            ?.takeIf(::isDid)
            ?: http.fetchObject(
                "${endpoints.handleResolver}/xrpc/com.atproto.identity.resolveHandle?handle=" +
                    name.encodeURLParameter(),
            )["did"].asText()?.takeIf(::isDid)
            ?: throw SpaceReadException("handle does not resolve")
    }
}

internal inline fun <T> runCatchingRead(block: () -> T): T? =
    try {
        block()
    } catch (_: SpaceReadException) {
        null
    }
