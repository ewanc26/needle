package uk.ewancroft.needle.shared.space

import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertTrue

class SpaceSignatureTest {
    @Test
    fun theSignatureVerifiesOverTheRfc9421Base() {
        repeat(32) {
            val key = newSpaceKey()
            val headers = credentialHeaders("token", "did:plc:alice", key)
            val base = "\"authorization\": Atproto-Space-Credential token\n" +
                "\"atproto-space-audience\": did:plc:alice\n" +
                "\"@signature-params\": (\"authorization\" \"atproto-space-audience\")" +
                ";tag=\"atproto-space-credential\""
            val signature = Base64.getDecoder()
                .decode(headers.getValue("signature").removePrefix("sig=:").removeSuffix(":"))

            val point = key.publicPoint
            val curve = AlgorithmParameters.getInstance("EC")
                .apply { init(ECGenParameterSpec("secp256r1")) }
                .getParameterSpec(ECParameterSpec::class.java)
            val public = KeyFactory.getInstance("EC").generatePublic(
                ECPublicKeySpec(
                    ECPoint(
                        BigInteger(1, point.copyOfRange(1, 33)),
                        BigInteger(1, point.copyOfRange(33, 65)),
                    ),
                    curve,
                ),
            )
            val verifier = Signature.getInstance("SHA256withECDSAinP1363Format")
            verifier.initVerify(public)
            verifier.update(base.encodeToByteArray())
            assertTrue(verifier.verify(signature))
        }
    }

    @Test
    fun padsShortIntegersAndDropsSignBytes() {
        // r = 1, s = 0x80 with its DER sign byte.
        val der = byteArrayOf(0x30, 0x07, 0x02, 0x01, 0x01, 0x02, 0x02, 0x00, 0x80.toByte())
        val expected = ByteArray(64).also { it[31] = 1; it[63] = 0x80.toByte() }
        assertContentEquals(expected, rawSignature(der))
    }
}
