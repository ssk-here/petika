package com.petika.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Envelope encryption for the Secure section:
 * a random data key (DEK) encrypts secure.txt; the DEK itself is stored
 * wrapped by a PIN/password-derived key, and optionally also wrapped by an
 * Android Keystore key used after fingerprint auth.
 */
object SecureCrypto {

    private const val KEYSTORE_ALIAS = "keepsake_dek_wrap"
    private const val GCM_IV_LEN = 12
    private const val GCM_TAG_BITS = 128

    fun randomKey(): SecretKey =
        SecretKeySpec(ByteArray(32).also { SecureRandom().nextBytes(it) }, "AES")

    fun randomSalt(): ByteArray = ByteArray(16).also { SecureRandom().nextBytes(it) }

    // OWASP-current PBKDF2-HMAC-SHA256 work factor (raised from 120k, P1-3c).
    const val PBKDF2_ITERATIONS = 600_000

    fun deriveKey(secret: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(secret, salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }

    /** Returns iv + ciphertext. */
    fun encrypt(key: SecretKey, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.iv + cipher.doFinal(plain)
    }

    /** Throws AEADBadTagException (subclass of GeneralSecurityException) on wrong key. */
    fun decrypt(key: SecretKey, data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = data.copyOfRange(0, GCM_IV_LEN)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(data.copyOfRange(GCM_IV_LEN, data.size))
    }

    fun wrapDek(wrappingKey: SecretKey, dek: SecretKey): String =
        toBase64(encrypt(wrappingKey, dek.encoded))

    fun unwrapDek(wrappingKey: SecretKey, wrapped: String): SecretKey =
        SecretKeySpec(decrypt(wrappingKey, fromBase64(wrapped)), "AES")

    /** Hardware-backed key used for the fingerprint-unlock convenience path. */
    fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEYSTORE_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    fun toBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun fromBase64(s: String): ByteArray = Base64.getDecoder().decode(s)
}
