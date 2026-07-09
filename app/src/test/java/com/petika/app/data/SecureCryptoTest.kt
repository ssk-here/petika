package com.petika.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.GeneralSecurityException

/**
 * TEST SUITE: Secure section — envelope encryption for secure.txt.
 *
 * Design under test: a random 256-bit data key (DEK) encrypts the secure
 * notes with AES-GCM; the DEK is stored "wrapped" (encrypted) by a key
 * derived from the user's PIN/password via PBKDF2-HMAC-SHA256 with a random
 * salt. A wrong PIN must fail loudly (GCM authentication error), never
 * return garbage plaintext. These tests run REAL cryptography on the JVM —
 * no mocks — exercising exactly the code path the app runs, including
 * restart behavior (the app deliberately re-locks on every restart).
 */
class SecureCryptoTest {

    /** Text encrypted with a key must decrypt back byte-exact with the same key. */
    @Test
    fun encryptDecrypt_roundTripsPlaintext() {
        val key = SecureCrypto.randomKey()
        val secret = "bank pin 1234\ncard: 4111-xxxx ₹".toByteArray(Charsets.UTF_8)

        assertArrayEquals(secret, SecureCrypto.decrypt(key, SecureCrypto.encrypt(key, secret)))
    }

    /** An EMPTY secure note (user saved nothing yet) must encrypt and decrypt without error. */
    @Test
    fun encryptDecrypt_emptyPlaintext() {
        val key = SecureCrypto.randomKey()

        assertArrayEquals(ByteArray(0), SecureCrypto.decrypt(key, SecureCrypto.encrypt(key, ByteArray(0))))
    }

    /** A large secure note (100 KB of text) must round-trip intact. */
    @Test
    fun encryptDecrypt_largePayload() {
        val key = SecureCrypto.randomKey()
        val big = ByteArray(100_000) { (it % 251).toByte() }

        assertArrayEquals(big, SecureCrypto.decrypt(key, SecureCrypto.encrypt(key, big)))
    }

    /** Encrypting the same text twice must yield different ciphertexts (random IV per encryption). */
    @Test
    fun encrypt_usesFreshIvEveryTime() {
        val key = SecureCrypto.randomKey()
        val plain = "same text".toByteArray()

        assertNotEquals(
            SecureCrypto.encrypt(key, plain).toList(),
            SecureCrypto.encrypt(key, plain).toList()
        )
    }

    /** Decrypting with the WRONG key must throw (GCM tag mismatch) — this is how a wrong PIN is detected. */
    @Test
    fun decrypt_withWrongKey_throwsInsteadOfReturningGarbage() {
        val encrypted = SecureCrypto.encrypt(SecureCrypto.randomKey(), "secret".toByteArray())

        assertThrows(GeneralSecurityException::class.java) {
            SecureCrypto.decrypt(SecureCrypto.randomKey(), encrypted)
        }
    }

    /** Tampering with the ciphertext (bit flip) must be detected and rejected. */
    @Test
    fun decrypt_tamperedCiphertext_throws() {
        val key = SecureCrypto.randomKey()
        val encrypted = SecureCrypto.encrypt(key, "secret".toByteArray())
        encrypted[encrypted.size - 1] = (encrypted[encrypted.size - 1].toInt() xor 1).toByte()

        assertThrows(GeneralSecurityException::class.java) { SecureCrypto.decrypt(key, encrypted) }
    }

    /**
     * RESTART/UNLOCK CHAIN: the app re-locks on every restart; unlocking
     * re-derives the key from PIN + stored salt. Same PIN + same salt must
     * always produce the same key, or no one could ever unlock again.
     */
    @Test
    fun deriveKey_isDeterministicForSamePinAndSalt() {
        val salt = SecureCrypto.randomSalt()

        assertArrayEquals(
            SecureCrypto.deriveKey("1234".toCharArray(), salt).encoded,
            SecureCrypto.deriveKey("1234".toCharArray(), salt).encoded
        )
    }

    /** A different salt must yield a different key (no rainbow-table reuse across installs). */
    @Test
    fun deriveKey_differsAcrossSalts() {
        val k1 = SecureCrypto.deriveKey("1234".toCharArray(), SecureCrypto.randomSalt())
        val k2 = SecureCrypto.deriveKey("1234".toCharArray(), SecureCrypto.randomSalt())

        assertNotEquals(k1.encoded.toList(), k2.encoded.toList())
    }

    /** Full unlock chain: wrap the DEK with a PIN-derived key, unwrap it, and decrypt the notes. */
    @Test
    fun wrapAndUnwrapDek_restoresExactKey() {
        val salt = SecureCrypto.randomSalt()
        val pinKey = SecureCrypto.deriveKey("4321".toCharArray(), salt)
        val dek = SecureCrypto.randomKey()
        val notes = SecureCrypto.encrypt(dek, "my secrets".toByteArray())

        val unwrapped = SecureCrypto.unwrapDek(pinKey, SecureCrypto.wrapDek(pinKey, dek))

        assertArrayEquals(dek.encoded, unwrapped.encoded)
        assertEquals("my secrets", String(SecureCrypto.decrypt(unwrapped, notes)))
    }

    /** Unwrapping with a key derived from the WRONG PIN must throw — the "Wrong PIN" path. */
    @Test
    fun unwrapDek_withWrongPin_throws() {
        val salt = SecureCrypto.randomSalt()
        val rightKey = SecureCrypto.deriveKey("1111".toCharArray(), salt)
        val wrongKey = SecureCrypto.deriveKey("2222".toCharArray(), salt)
        val wrapped = SecureCrypto.wrapDek(rightKey, SecureCrypto.randomKey())

        assertThrows(GeneralSecurityException::class.java) { SecureCrypto.unwrapDek(wrongKey, wrapped) }
    }

    /** Base64 helpers must round-trip arbitrary bytes — secure.txt stores ciphertext as Base64 text. */
    @Test
    fun base64Helpers_roundTripBinaryData() {
        val bytes = ByteArray(256) { it.toByte() }

        assertArrayEquals(bytes, SecureCrypto.fromBase64(SecureCrypto.toBase64(bytes)))
    }
}
