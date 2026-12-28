package app.sesle

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.view.WindowManager
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.DefaultDecoderFactory

internal const val SCAN_COPY = 47
private const val PREFIX = "sesle-copy-v1:"

internal fun transferQr(code: String): Bitmap {
    val matrix = QRCodeWriter().encode(PREFIX + code, BarcodeFormat.QR_CODE, 400, 400)
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

/** An in-process, QR-only scanner. No image capture, storage, arbitrary URLs or network requests. */
class TransferScanner : Activity() {
    private lateinit var camera: BarcodeView
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        camera = BarcodeView(this).apply {
            decoderFactory = DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
            decodeContinuous { result ->
                val value = result.text ?: return@decodeContinuous
                if (value.startsWith(PREFIX) && LibraryShare.validCode(value.removePrefix(PREFIX))) {
                    stopDecoding()
                    setResult(RESULT_OK, Intent().putExtra("code", value.removePrefix(PREFIX)))
                    finish()
                }
            }
        }
        setContentView(column().apply {
            pad(20, 36)
            put(section(getString(R.string.transfer_scan)))
            put(camera, h = 0, weight = 1f, top = 20)
            put(action(getString(R.string.home_cancel)) { finish() }, top = 16)
        })
        if (!permitted()) requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 1)
    }
    private fun permitted() = checkSelfPermission(android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    override fun onResume() {
        super.onResume()
        if (permitted()) camera.resume()
    }
    override fun onPause() {
        camera.pause()
        super.onPause()
    }
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (!permitted()) finish() else camera.resume()
    }
}

internal class RecentCode(private val store: SecretStore, private val now: () -> Long = System::currentTimeMillis) {
    fun remember(code: String) = store.write(now().toString() + ":" + code)
    fun forget() = store.clear()
    fun read(): String? = runCatching {
        val value = store.read() ?: return null
        if (now() - value.substringBefore(':').toLong() !in 0L until 900_000L) {
            forget()
            return null
        }
        value.substringAfter(':')
    }.getOrNull()
}
