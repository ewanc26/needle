@file:OptIn(ExperimentalForeignApi::class)

package uk.ewancroft.needle.shared.space

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.kCFNumberIntType
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Security.SecKeyCopyExternalRepresentation
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyCreateSignature
import platform.Security.SecKeyRef
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecKeyAlgorithmECDSASignatureMessageRFC4754SHA256
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.createCleaner
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.value

internal actual fun newSpaceKey(): SpaceKey = SecSpaceKey(generate())

private fun generate(): SecKeyRef = memScoped {
    val size = alloc<IntVar>().apply { value = 256 }
    val number = CFNumberCreate(null, kCFNumberIntType, size.ptr)
    val attributes = CFDictionaryCreateMutable(
        null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr,
    )
    try {
        CFDictionarySetValue(attributes, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
        CFDictionarySetValue(attributes, kSecAttrKeySizeInBits, number)
        checkNotNull(SecKeyCreateRandomKey(attributes, null)) { "could not make a signing key" }
    } finally {
        CFRelease(attributes)
        CFRelease(number)
    }
}

private fun CFDataRef.toBytesAndRelease(): ByteArray = try {
    checkNotNull(CFDataGetBytePtr(this)).reinterpret<kotlinx.cinterop.ByteVar>()
        .readBytes(CFDataGetLength(this).convert())
} finally {
    CFRelease(this)
}

private class SecSpaceKey(private val key: SecKeyRef) : SpaceKey {
    @OptIn(ExperimentalNativeApi::class)
    @Suppress("unused")
    private val cleaner = createCleaner(key) { CFRelease(it) }

    override val publicPoint: ByteArray = run {
        val public = checkNotNull(SecKeyCopyPublicKey(key)) { "no public key" }
        try {
            checkNotNull(SecKeyCopyExternalRepresentation(public, null)).toBytesAndRelease()
        } finally {
            CFRelease(public)
        }
    }

    // RFC 4754 is already r || s.
    override fun sign(message: ByteArray): ByteArray {
        val data = message.asUByteArray().usePinned {
            CFDataCreate(null, it.addressOf(0), message.size.convert())
        }
        try {
            return checkNotNull(
                SecKeyCreateSignature(key, kSecKeyAlgorithmECDSASignatureMessageRFC4754SHA256, data, null),
            ) { "could not sign" }.toBytesAndRelease()
        } finally {
            CFRelease(data)
        }
    }
}
