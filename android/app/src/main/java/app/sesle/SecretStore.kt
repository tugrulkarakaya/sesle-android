package app.sesle

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Serialize first use across the bubble and the activity. API keys use their original alias. */
internal object DeviceKeys {
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @Synchronized fun get(alias: String): SecretKey {
        (store().getKey(alias, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return generator.generateKey()
    }

    @Synchronized fun delete(alias: String) = store().deleteEntry(alias)
}

/** One encrypted, replaceable file per collection. Never fall back to plaintext. */
internal class SecretStore internal constructor(
    dir: File, name: String, private val key: (String) -> SecretKey
) {
    constructor(context: Context, name: String) : this(context.noBackupFilesDir, name, DeviceKeys::get)

    init { require(name.matches(Regex("[a-zA-Z0-9_.-]{1,64}"))) }
    private val alias = "sesle.data.v1.$name"
    private val file = AtomicFile(File(dir, alias))

    fun read(): String? = synchronized(lock) {
        if (!file.baseFile.exists()) return@synchronized null
        check(file.baseFile.length() in 28L..(MAX_BYTES + 28L))
        val bytes = file.readFully()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(alias), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(alias.toByteArray())
        cipher.doFinal(bytes, 12, bytes.size - 12).toString(Charsets.UTF_8)
    }

    fun write(text: String) = synchronized(lock) {
        val bytes = text.toByteArray()
        require(bytes.size <= MAX_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(alias))
        check(cipher.iv.size == 12)
        cipher.updateAAD(alias.toByteArray())
        val sealed = cipher.doFinal(bytes)
        val out = file.startWrite()
        try {
            out.write(cipher.iv)
            out.write(sealed)
            file.finishWrite(out)
        } catch (error: Throwable) {
            file.failWrite(out)
            throw error
        }
    }

    fun clear() = synchronized(lock) {
        file.delete()
        check(!file.baseFile.exists())
    }

    private companion object {
        val lock = Any()
        const val MAX_BYTES = 8 * 1024 * 1024
    }
}
