package uk.ewancroft.needle.shared.space

/**
 * A throwaway P-256 key that a space credential is bound to. A new one is made
 * for each credential and never stored.
 */
internal interface SpaceKey {
    /** The 65-byte uncompressed point, `0x04 || x || y`. */
    val publicPoint: ByteArray

    /** ECDSA with SHA-256, as the 64 bytes `r || s`. */
    fun sign(message: ByteArray): ByteArray
}

internal expect fun newSpaceKey(): SpaceKey
