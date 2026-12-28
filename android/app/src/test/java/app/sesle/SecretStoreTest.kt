package app.sesle

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecretStoreTest {
    @Test fun encryptedFilesArePrivateToEachCollection() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val folder = RuntimeEnvironment.getApplication().noBackupFilesDir
        val first = SecretStore(folder, "testa") { key }
        val second = SecretStore(folder, "testb") { key }
        val text = "sample · signature"
        assertNull(first.read())
        first.write(text)
        assertEquals(text, first.read())
        val file = File(folder, "sesle.data.v1.testa")
        val bytes = file.readBytes()
        assertFalse(String(bytes).contains(text))
        first.write(text)
        assertFalse(bytes.contentEquals(file.readBytes()))
        File(folder, "sesle.data.v1.testb").writeBytes(bytes)
        assertThrows(java.security.GeneralSecurityException::class.java) { second.read() }
        first.clear()
        assertNull(first.read())
    }
}
