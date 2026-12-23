package uk.ewancroft.needle.shared.space

import kotlin.io.encoding.Base64

private const val PARAMETERS =
    "(\"authorization\" \"atproto-space-audience\");tag=\"atproto-space-credential\""

/**
 * The headers that present a space credential: an RFC 9421 signature over the
 * credential and the DID whose repo (or space) is being asked for.
 */
internal fun credentialHeaders(credential: String, audience: String, key: SpaceKey): Map<String, String> {
    val authorization = "Atproto-Space-Credential $credential"
    val base = "\"authorization\": $authorization\n" +
        "\"atproto-space-audience\": $audience\n" +
        "\"@signature-params\": $PARAMETERS"
    val signature = Base64.Default.encode(key.sign(base.encodeToByteArray()))
    return mapOf(
        "authorization" to authorization,
        "atproto-space-audience" to audience,
        "signature-input" to "sig=$PARAMETERS",
        "signature" to "sig=:$signature:",
    )
}
