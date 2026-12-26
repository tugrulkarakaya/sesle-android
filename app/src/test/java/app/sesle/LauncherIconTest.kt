package app.sesle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LauncherIconTest {
    private val size = 240

    private fun render(drawable: Drawable): Bitmap {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    @Test fun manifestIconShowsSpeechBubbleAndFourTransparentWaveformBarsWhenThemed() {
        val app = RuntimeEnvironment.getApplication()
        val icon = app.getDrawable(app.applicationInfo.icon) as AdaptiveIconDrawable
        val bitmap = render(icon)
        val file = File("build/test-screens/launcher.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val pixels = IntArray(size * size)
        bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
        for ((hex, percent) in mapOf("#FF8969" to 20, "#102F2C" to 10, "#FFF7E1" to 1)) {
            val expected = Color.parseColor(hex)
            assertTrue("Missing $hex", pixels.count { it == expected } > pixels.size * percent / 100)
        }

        // Scan across the bubble where all four cutouts cross the same row.
        // The outer transparent margins do not count as gaps.
        val mono = render(checkNotNull(icon.monochrome))
        val rowsWithFourGaps = (0 until size).count { y ->
            var opaque = false
            var segments = 0
            for (x in 0 until size) {
                val alpha = Color.alpha(mono.getPixel(x, y))
                if (alpha == 255 && !opaque) {
                    segments++
                    opaque = true
                } else if (alpha == 0) {
                    opaque = false
                }
            }
            segments == 5
        }
        assertTrue("Expected four transparent bars inside the bubble", rowsWithFourGaps >= 3)
    }
}
