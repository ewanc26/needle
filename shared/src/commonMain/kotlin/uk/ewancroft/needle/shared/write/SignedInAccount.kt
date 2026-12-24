package uk.ewancroft.needle.shared.write

import kotlinx.serialization.json.JsonObject

/**
 * An account that can make authenticated calls to its own PDS. How it signs in
 * is its own business: OAuth with DPoP needs a proof for each method and URL, so
 * nothing outside an implementation sees a token.
 *
 * No app has an implementation yet. The only one is in the JVM sandbox harness.
 */
internal interface SignedInAccount {
    val did: String

    /**
     * Calls the XRPC procedure [method] and returns its answer. Throws
     * [WriteException] if the server refuses or cannot be heard from.
     */
    suspend fun procedure(method: String, input: JsonObject): JsonObject
}

/** Why a write failed. */
internal class WriteException(
    message: String,
    /** True if the server may have made the change anyway, so check before trying again. */
    val outcomeUnknown: Boolean,
    val status: Int? = null,
    val code: String? = null,
    /** The record the write was aimed at. */
    val uri: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause) {
    companion object {
        // A proxy can answer these after the request has reached the server.
        private val TIMED_OUT = setOf(408, 499)

        /** A client error is a refusal; a timeout or anything else leaves the outcome open. */
        fun answered(method: String, status: Int, code: String?) = WriteException(
            "$method answered $status${code?.let { " $it" }.orEmpty()}",
            outcomeUnknown = status !in 400..499 || status in TIMED_OUT,
            status = status,
            code = code,
        )
    }
}
