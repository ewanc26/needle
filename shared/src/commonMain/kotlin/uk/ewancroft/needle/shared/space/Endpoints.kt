package uk.ewancroft.needle.shared.space

/**
 * The only two servers the reader is told about; every other address comes from
 * a handle or a DID document. Apps always use [PRODUCTION]. The JVM sandbox
 * harness swaps in a local network's.
 */
internal data class Endpoints(
    val plcDirectory: String,
    /** Asked for a handle only when the handle's own well-known file does not answer. */
    val handleResolver: String,
) {
    companion object {
        val PRODUCTION = Endpoints("https://plc.directory", "https://public.api.bsky.app")
    }
}
