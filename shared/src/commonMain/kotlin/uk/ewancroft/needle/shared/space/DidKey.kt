package uk.ewancroft.needle.shared.space

private const val BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

internal fun base58(bytes: ByteArray): String {
    val digits = mutableListOf<Int>() // least significant first
    for (byte in bytes) {
        var carry = byte.toInt() and 0xFF
        for (i in digits.indices) {
            carry += digits[i] shl 8
            digits[i] = carry % 58
            carry /= 58
        }
        while (carry > 0) {
            digits += carry % 58
            carry /= 58
        }
    }
    val zeros = bytes.takeWhile { it == 0.toByte() }.size
    return "1".repeat(zeros) + digits.asReversed().joinToString("") { BASE58[it].toString() }
}

/** `did:key` for an uncompressed P-256 point: multicodec 0x1200 and the compressed point. */
internal fun p256DidKey(point: ByteArray): String {
    require(point.size == 65 && point[0] == 4.toByte()) { "not an uncompressed P-256 point" }
    val parity = (2 + (point[64].toInt() and 1)).toByte()
    return "did:key:z" + base58(byteArrayOf(0x80.toByte(), 0x24, parity) + point.copyOfRange(1, 33))
}
