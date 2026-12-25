package uk.ewancroft.needle.shared.space

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareRequest
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.utils.io.readBuffer
import kotlin.coroutines.cancellation.CancellationException
import uk.ewancroft.needle.shared.asText
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/** Why a circle could not be read. [code] is the server's XRPC error name, if it gave one. */
open class SpaceReadException(message: String, val status: Int? = null, val code: String? = null) :
    Exception(message)

/** A response over [MAX_BODY]. A listing asks again for a smaller page. */
internal class OversizedResponse(host: String) : SpaceReadException("$host sent too much")

private const val MAX_BODY = 8L * 1024 * 1024

/** Redirects are refused so that a credential is only ever sent where it was meant to go. */
internal fun HttpClient.hardened(): HttpClient = config {
    followRedirects = false
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 10_000
    }
}

/** A successful response body, read no further than [MAX_BODY]. */
internal suspend fun HttpClient.fetchText(
    url: String,
    headers: Map<String, String> = emptyMap(),
    jsonBody: String? = null,
    received: (bytes: Int) -> Unit = {},
): String {
    val host = Url(url).host
    try {
        return prepareRequest(url) {
            method = if (jsonBody == null) HttpMethod.Get else HttpMethod.Post
            headers.forEach { (name, value) -> header(name, value) }
            if (jsonBody != null) {
                contentType(ContentType.Application.Json)
                setBody(jsonBody)
            }
        }.execute { response ->
            val bytes = response.bodyAsChannel().readBuffer(MAX_BODY + 1).readByteArray()
            if (bytes.size > MAX_BODY) throw OversizedResponse(host)
            val text = bytes.decodeToString()
            val status = response.status.value
            if (status !in 200..299) {
                val code = parseObject(text)?.get("error").asText()
                throw SpaceReadException("$host answered $status", status, code)
            }
            received(bytes.size)
            text
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: SpaceReadException) {
        throw e
    } catch (e: Exception) {
        throw SpaceReadException("could not reach $host: ${e.message}")
    }
}

internal suspend fun HttpClient.fetchObject(
    url: String,
    headers: Map<String, String> = emptyMap(),
    jsonBody: String? = null,
    received: (bytes: Int) -> Unit = {},
): JsonObject = parseObject(fetchText(url, headers, jsonBody, received))
    ?: throw SpaceReadException("${Url(url).host} did not send a JSON object")

private fun parseObject(text: String): JsonObject? =
    runCatching { Json.parseToJsonElement(text) as? JsonObject }.getOrNull()
