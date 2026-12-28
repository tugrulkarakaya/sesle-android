package app.sesle

import java.security.GeneralSecurityException
import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class SyncCipherTest {
    private val password = "Café 🍋 例 0123"
    private val json = """{"note":"Hello 🇬🇧 中文 👋","version":1}"""
    // Generated independently with node:crypto pbkdf2Sync and createCipheriv("aes-256-gcm").
    // Salt 00..0f, nonce 10..1b.
    private val fixture = Base64.getDecoder().decode(
        "U0VTTEVTWU4BAAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaG3H3NNCLx+5E2/B6mMyeAlq9f7RB7GfSz4WscmYPTY0Tw0Vb+dczl5KQmD16GsRtLldQ+NsJLzm2xuYMAGytf9Z0"
    )

    @Test fun decryptsIndependentUtf8Fixture() {
        assertEquals(json, SyncCipher.decrypt(fixture, password))
    }

    @Test fun roundTripUsesFreshSaltAndNonce() {
        val first = SyncCipher.encrypt(json, password)
        val second = SyncCipher.encrypt(json, password)
        assertEquals(json.toByteArray().size + 53, first.size)
        assertFalse(first.copyOfRange(9, 25).contentEquals(second.copyOfRange(9, 25)))
        assertFalse(first.copyOfRange(25, 37).contentEquals(second.copyOfRange(25, 37)))
        assertEquals(json, SyncCipher.decrypt(first, password))
    }

    @Test fun invalidPasswordAndCorruptedContentNeverReturnPlaintext() {
        assertThrows(GeneralSecurityException::class.java) { SyncCipher.decrypt(fixture, password + " ") }
        for (offset in listOf(10, 26, 37, fixture.lastIndex)) {
            val changed = fixture.copyOf()
            changed[offset] = (changed[offset].toInt() xor 1).toByte()
            assertThrows(GeneralSecurityException::class.java) { SyncCipher.decrypt(changed, password) }
        }
        assertThrows(GeneralSecurityException::class.java) { SyncCipher.decrypt(fixture.copyOf(fixture.size - 1), password) }
    }

    @Test fun rejectsInvalidHeadersAndOversizedFiles() {
        for (invalid in listOf(ByteArray(0), fixture.copyOf(53), fixture.copyOf().apply { this[0] = 0 },
            fixture.copyOf().apply { this[8] = 2 }, ByteArray(SyncCipher.MAX_BYTES + 1))) {
            assertThrows(IllegalArgumentException::class.java) { SyncCipher.decrypt(invalid, password) }
        }
        assertThrows(IllegalArgumentException::class.java) {
            SyncCipher.encrypt("a".repeat(SyncCipher.MAX_BYTES - 52), password)
        }
    }
}
