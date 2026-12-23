package uk.ewancroft.needle.shared.space

import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec

internal actual fun newSpaceKey(): SpaceKey {
    val pair = KeyPairGenerator.getInstance("EC")
        .apply { initialize(ECGenParameterSpec("secp256r1")) }
        .generateKeyPair()
    val point = (pair.public as ECPublicKey).w
    return object : SpaceKey {
        override val publicPoint =
            byteArrayOf(4) + fixed(point.affineX) + fixed(point.affineY)

        override fun sign(message: ByteArray): ByteArray {
            // Android has no P1363 output format, so convert from DER.
            val der = Signature.getInstance("SHA256withECDSA").run {
                initSign(pair.private)
                update(message)
                sign()
            }
            return rawSignature(der)
        }
    }
}

/** A non-negative integer as exactly 32 big-endian bytes. */
private fun fixed(value: BigInteger): ByteArray {
    val bytes = value.toByteArray().let { if (it.size > 32) it.copyOfRange(it.size - 32, it.size) else it }
    return ByteArray(32 - bytes.size) + bytes
}

/** `SEQUENCE { INTEGER r, INTEGER s }` to `r || s`. P-256 lengths fit in one byte. */
internal fun rawSignature(der: ByteArray): ByteArray {
    require(der.size > 8 && der[0] == 0x30.toByte()) { "not a DER signature" }
    var at = 2
    fun integer(): BigInteger {
        require(der[at] == 0x02.toByte()) { "not a DER integer" }
        val length = der[at + 1].toInt()
        val value = BigInteger(1, der.copyOfRange(at + 2, at + 2 + length))
        at += 2 + length
        return value
    }
    return fixed(integer()) + fixed(integer())
}
