package org.munassiq.app.telegram

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import javax.crypto.AEADBadTagException
import javax.crypto.spec.SecretKeySpec

class SealedCatalogTest {
    private val password = "correct horse battery staple"
    private val salt = ByteArray(16) { it.toByte() }
    private val key = SecretKeySpec(ByteArray(32) { (it * 7).toByte() }, "AES")

    @Test
    fun inviteKeyMatchesPbkdf2HmacSha256KnownAnswer() {
        // Computed with an independent implementation: PBKDF2-HMAC-SHA256, 600000 iterations, 32 bytes.
        val derived = SealedCatalog.inviteKey(password, salt)
        assertEquals("ef177144eec9420cbc1093d2a8b344a92bc506d0d4ec9c028dd19f8324d8c1e6",
            derived.encoded.joinToString("") { "%02x".format(it.toInt() and 0xff) })
    }

    @Test
    fun inviteKeyRejectsShortPasswordsAndWrongSaltSizes() {
        assertEquals(Problem.INPUT, assertThrows(CatalogFailure::class.java) {
            SealedCatalog.inviteKey("short-pass", salt)
        }.problem)
        assertEquals(Problem.INPUT, assertThrows(CatalogFailure::class.java) {
            SealedCatalog.inviteKey(password, ByteArray(15))
        }.problem)
    }

    @Test
    fun sealedBytesRoundTripAndBindTheirAssociatedData() {
        val plain = "catalog".encodeToByteArray()
        val sealed = SealedCatalog.encrypt(key, "context-a", plain)
        // A 12-byte nonce, the ciphertext, and a 16-byte authentication tag.
        assertEquals(12 + plain.size + 16, sealed.size)
        assertArrayEquals(plain, SealedCatalog.decrypt(key, "context-a", sealed))
        assertThrows(AEADBadTagException::class.java) { SealedCatalog.decrypt(key, "context-b", sealed) }
    }

    @Test
    fun tamperedOrTruncatedBytesAreRejected() {
        val sealed = SealedCatalog.encrypt(key, "context-a", "catalog".encodeToByteArray())
        val tampered = sealed.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertThrows(AEADBadTagException::class.java) { SealedCatalog.decrypt(key, "context-a", tampered) }
        assertEquals(Problem.INVALID, assertThrows(CatalogFailure::class.java) {
            SealedCatalog.decrypt(key, "context-a", ByteArray(27))
        }.problem)
    }
}
