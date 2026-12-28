package app.sesle

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * V1 binary format: SESLESYN | 0x01 | salt[16] | nonce[12] | ciphertext | GCM tag[16].
 * All 37 header bytes are AAD. PBKDF2-HMAC-SHA256 uses the unmodified UTF-8 password.
 * Run on a background thread. The caller validates the decrypted JSON schema.
 */
internal object SyncCipher {
    const val MAX_BYTES = 7 * 1024 * 1024
    private const val HEADER_SIZE = 37
    private const val TAG_SIZE = 16
    private const val OVERHEAD = HEADER_SIZE + TAG_SIZE
    private val prefix = "SESLESYN\u0001".toByteArray(Charsets.US_ASCII)
    private val random = SecureRandom()

    fun isIncompleteWrite(observed: ByteArray, expected: ByteArray): Boolean =
        observed.size in HEADER_SIZE until expected.size && observed.indices.all { observed[it] == expected[it] }

    fun encrypt(json: String, password: String): ByteArray {
        require(json.length in 1..MAX_BYTES - OVERHEAD)
        val plaintext = json.encodeToByteArray(throwOnInvalidSequence = true)
        try {
            require(plaintext.size <= MAX_BYTES - OVERHEAD)
            val header = ByteArray(HEADER_SIZE).also(random::nextBytes)
            prefix.copyInto(header)
            val cipher = cipher(Cipher.ENCRYPT_MODE, header, password)
            return ByteArray(OVERHEAD + plaintext.size).also { output ->
                header.copyInto(output)
                val written = cipher.doFinal(plaintext, 0, plaintext.size, output, HEADER_SIZE)
                check(written == plaintext.size + TAG_SIZE)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    fun decrypt(bytes: ByteArray, password: String): String {
        require(bytes.size in (OVERHEAD + 1)..MAX_BYTES)
        val header = bytes.copyOfRange(0, HEADER_SIZE)
        require(prefix.indices.all { header[it] == prefix[it] })
        val plaintext = cipher(Cipher.DECRYPT_MODE, header, password)
            .doFinal(bytes, HEADER_SIZE, bytes.size - HEADER_SIZE)
        return try {
            plaintext.decodeToString(throwOnInvalidSequence = true)
        } finally {
            plaintext.fill(0)
        }
    }

    private fun cipher(mode: Int, header: ByteArray, password: String): Cipher {
        require(password.isNotEmpty())
        val salt = header.copyOfRange(prefix.size, prefix.size + 16)
        val nonce = header.copyOfRange(prefix.size + 16, HEADER_SIZE)
        val chars = password.toCharArray()
        val spec = try { PBEKeySpec(chars, salt, 600_000, 256) } finally { chars.fill('\u0000') }
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
                updateAAD(header)
            }
        } finally {
            key.fill(0)
        }
    }
}
