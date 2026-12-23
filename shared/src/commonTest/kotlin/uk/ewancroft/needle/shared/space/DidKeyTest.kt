package uk.ewancroft.needle.shared.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class DidKeyTest {
    @Test
    fun encodesBase58() {
        assertEquals("2NEpo7TZRRrLZSi2U", base58("Hello World!".encodeToByteArray()))
        assertEquals("11233QC4", base58(byteArrayOf(0, 0, 0x28, 0x7f, 0xb4.toByte(), 0xcd.toByte())))
    }

    @Test
    fun aFreshPlatformKeySignsAndNamesItself() {
        val key = newSpaceKey()
        assertEquals(65, key.publicPoint.size)
        assertTrue(p256DidKey(key.publicPoint).startsWith("did:key:zDn"))
        assertEquals(64, key.sign(byteArrayOf(1, 2, 3)).size)
    }

    @Test
    fun rejectsAPointThatIsNotUncompressed() {
        assertFailsWith<IllegalArgumentException> { p256DidKey(ByteArray(33)) }
    }
}
