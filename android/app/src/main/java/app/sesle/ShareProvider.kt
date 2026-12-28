package app.sesle

import android.content.ClipData
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.util.UUID

/** Read-only share URI. The system grants access to the chosen recipient. No plaintext cache file. */
class ShareProvider : ContentProvider() {
    private data class Copy(val uri: Uri, val data: ByteArray, val expires: Long)
    companion object {
        private const val MIME = "application/vnd.sesle.copy"
        private const val TTL = 600_000L
        private const val FILENAME = "Sesle.seslecopy"
        @Volatile private var current: Copy? = null

        internal fun send(context: Context, data: ByteArray): Intent {
            val uri = Uri.Builder().scheme("content").authority(context.packageName + ".transfer")
                .appendPath(UUID.randomUUID().toString()).appendPath(FILENAME).build()
            current = Copy(uri, data, SystemClock.elapsedRealtime() + TTL)
            Handler(Looper.getMainLooper()).postDelayed({
                if (current?.uri == uri) current = null
            }, TTL)
            return Intent(Intent.ACTION_SEND).apply {
                type = MIME
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, FILENAME, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        private fun find(uri: Uri) = current?.takeIf {
            it.uri == uri && SystemClock.elapsedRealtime() < it.expires
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = if (find(uri) != null) MIME else null
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): MatrixCursor? {
        val copy = find(uri) ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            addRow(columns.map { column ->
                when (column) {
                    OpenableColumns.DISPLAY_NAME -> FILENAME
                    OpenableColumns.SIZE -> copy.data.size
                    else -> null
                }
            })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val copy = find(uri)?.takeIf { mode == "r" } ?: throw FileNotFoundException()
        return openPipeHelper(uri, MIME, null, copy.data) { pipe, _, _, _, bytes ->
            runCatching { ParcelFileDescriptor.AutoCloseOutputStream(pipe).use { it.write(bytes) } }
        }
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
}
