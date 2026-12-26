package app.sesle

import android.Manifest
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import app.sesle.speech.Transcript
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Review real, unscrolled viewports. Verify usable targets without pinning colors or coordinates. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "tr-w390dp-h850dp-xhdpi")
class VisualReviewTest {
    private fun review(language: String, scale: Float = 1f, block: MainActivity.() -> Unit) {
        val previous = RuntimeEnvironment.getFontScale()
        try {
            RuntimeEnvironment.setFontScale(scale)
            val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
            try {
                val home = controller.get()
                val config = home.resources.configuration
                assertEquals(language, config.locales[0].language)
                assertEquals(scale, config.fontScale, .01f)
                home.block()
            } finally {
                controller.pause().stop().destroy()
            }
        } finally {
            RuntimeEnvironment.setFontScale(previous)
        }
    }

    private fun MainActivity.ready() {
        getSharedPreferences("local", 0).edit().putString("secret", "simulated").apply()
        getPreferences(0).edit().putBoolean("bubbleTipDismissed", true).apply()
        shadowOf(application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        drawPage()
        assertNull(window.decorView.find(getString(R.string.home_bubble_setup)))
    }

    private fun MainActivity.capture(name: String, vararg actions: Int) {
        val screen = window.decorView
        val width = dp(resources.configuration.screenWidthDp)
        val height = dp(resources.configuration.screenHeightDp)
        screen.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        screen.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            screen.draw(Canvas(bitmap))
            val file = File("build/test-screens/review-$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally {
            bitmap.recycle()
        }
        val bounds = mutableListOf<Rect>()
        for (id in actions) {
            val label = getString(id)
            val target = generateSequence(screen.find(label)) { it.parent as? View }
                .firstOrNull { it.isClickable } ?: error("$name has no action for $label")
            val area = Rect()
            assertTrue("$name hides $label", target.isEnabled && target.isShown && target.getGlobalVisibleRect(area))
            assertTrue("$name clips $label", area.width() >= dp(48) && area.height() >= dp(48))
            assertFalse("$name overlaps $label", bounds.any { Rect.intersects(it, area) })
            bounds += area
        }
    }

    private fun MainActivity.result(name: String, long: Boolean = false) {
        val sample = getString(R.string.personal_formal_example)
        val text = if (long) listOf(sample, getString(R.string.spoken_body),
            getString(R.string.editing_body), getString(R.string.example_intro)).joinToString("\n\n") else sample
        val raw = if (long) text.lowercase(resources.configuration.locales[0]).replace("\n\n", " ")
            else getString(R.string.personal_very_casual_example)
        finished(Transcript(text, original = raw))
        capture(name, R.string.home_copy, R.string.journal_save_as_note, R.string.home_share)
        assertTrue(window.decorView.find(text)?.isShown == true)
    }

    @Test fun firstRunReadyRecordingAndResult() = review("tr") {
        capture("tr-setup", R.string.home_demo, R.string.home_choose_provider, R.string.home_microphone)
        ready()
        capture("tr-ready", R.string.home_start, R.string.home_help)
        phaseChanged(Phase.RECORDING)
        meter(37, .72f)
        capture("tr-recording", R.string.home_stop, R.string.home_cancel)
        phaseChanged(Phase.IDLE)
        result("tr-result")
        selectPage(Page.SETTINGS)
        capture("tr-settings", R.string.home_bubble, R.string.spoken, R.string.home_smart_edit)
    }

    @Config(qualifiers = "tr-w320dp-h640dp-xhdpi")
    @Test fun compactLongResult() = review("tr") {
        ready()
        result("tr-compact-result", long = true)
    }

    @Config(qualifiers = "de-w320dp-h640dp-xhdpi")
    @Test fun compactLargeType() = review("de", 1.3f) {
        ready()
        capture("de-compact-ready", R.string.home_start, R.string.home_help)
        result("de-compact-result", long = true)
    }
}
