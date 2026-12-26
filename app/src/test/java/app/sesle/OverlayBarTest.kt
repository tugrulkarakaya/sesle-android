package app.sesle

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import android.widget.TextView
import app.sesle.speech.Draft
import app.sesle.speech.DraftPair
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OverlayBarTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun accessibleBubbleControlsFollowTheSelectedLanguage() {
        val labels = mutableSetOf<String>()
        for (language in listOf("en", "tr", "es", "de", "fr", "pt")) {
            val translated = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
            })
            val ready = OverlayBar(translated, false).apply {
                ready(translated.getString(R.string.overlay_changed), {}, {}, {})
                fit()
            }
            val close = translated.getString(R.string.sheet_close)
            assertTrue("Unexpected fallback for $language", labels.add(close))
            assertNotNull(language, ready.find(close))
            assertTrue(language, ready.width <= translated.dp(308))
            val recording = OverlayBar(translated, false).apply {
                recording({}, {})
                sample(LIMIT - 1, .4f)
                fit()
            }
            assertNotNull(language, recording.find(translated.resources.getQuantityString(R.plurals.overlay_remaining, 1, 1)))
        }
    }

    private fun View.find(name: String): View? {
        if (contentDescription == name || (this as? TextView)?.text == name) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).find(name)?.let { return it }
        return null
    }

    private fun View.fit() {
        measure(View.MeasureSpec.makeMeasureSpec(context.dp(308), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    @Test fun microphoneStaysUnderThumbOnBothEdgesAndCopyIsOptional() {
        for (onLeft in listOf(false, true)) {
            var action = ""
            val mic = { action = "mic" }
            val close = { action = "close" }
            val idle = OverlayBar(context, onLeft).apply { idle(onStart = mic); fit() }
            val recording = OverlayBar(context, onLeft).apply {
                recording({ action = "stop" }, close)
                sample(31, .85f)
                fit()
            }
            val ready = OverlayBar(context, onLeft).apply {
                ready(null, mic, { action = "copy" }, close)
                fit()
            }
            fun distance(bar: View, name: String): Int {
                val button = bar.find(name)!!
                assertTrue(button.width >= context.dp(48))
                return (if (onLeft) button.left else bar.width - button.right) + button.width / 2
            }
            val origin = distance(idle, "Dictate with Sesle")
            assertEquals(origin, distance(recording, "Stop and insert"))
            assertEquals(origin, distance(ready, "Dictate with Sesle"))
            assertNotNull(recording.find("00:31"))
            recording.sample(LIMIT - 10, .4f)
            assertNotNull(recording.find("10 s"))
            assertNotNull(recording.find("Recording stops in 10 seconds"))
            recording.find("Stop and insert")!!.performClick()
            assertEquals("stop", action)
            ready.find("Copy last text")!!.performClick()
            assertEquals("copy", action)
            ready.find("Dictate with Sesle")!!.performClick()
            assertEquals("mic", action)
            ready.find("Close")!!.performClick()
            assertEquals("close", action)
        }
    }

    @Test fun searchRequiresAnExplicitEditorFlagAndExcludesPasswords() {
        val editor = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_DONE
            hintText = "Search"
        }
        assertFalse(editor.isSearchEditor())
        editor.imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_FULLSCREEN
        assertTrue(editor.isSearchEditor())
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        assertFalse(editor.isSearchEditor())
        editor.imeOptions = EditorInfo.IME_ACTION_NONE
        editor.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_FILTER
        assertTrue(editor.isSearchEditor())
    }

    @Test fun shrinkingPreservesHitAreaAndActiveControlsStayOpaque() {
        val width = context.dp(68)
        val bitmap = Bitmap.createBitmap(width * 4, width * 3, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(paper)
        for (size in 0..3) {
            for (mode in 0..2) {
                val bar = OverlayBar(context, false)
                val button = bar.idle(size, 76, mode != 0, mode == 2) {}
                bar.fit()
                assertEquals(width, bar.width)
                assertEquals(context.dp(60), button.width)
                assertEquals(.76f, button.alpha, .01f)
                canvas.save()
                canvas.translate((size * width).toFloat(), (mode * width).toFloat())
                bar.draw(canvas)
                canvas.restore()
                bar.compact(mode == 0)
                assertEquals(context.dp(60), button.height)
            }
        }
        val active = OverlayBar(context, false).apply { recording({}, {}) }
        assertEquals(1f, active.find("Stop and insert")!!.alpha, .01f)
        val file = File("build/test-screens/bubble-sizes.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun controlsFitNarrowScreen() {
        val states = listOf(
            OverlayBar(context, false).apply { idle {} },
            OverlayBar(context, false).apply {
                recording({}, {}, {}, null)
                for (level in listOf(.02f, .5f, .07f, .35f, .95f, .44f, .2f, .04f)) sample(14, level)
            },
            OverlayBar(context, false).apply {
                recording({}, {}, null, R.string.compose_mode)
                for (level in listOf(.2f, .6f, .8f, .35f, .5f, .2f, .4f, .07f)) sample(15, level)
            },
            OverlayBar(context, false).apply {
                recording({}, {}, null, R.string.compose_revise)
                for (level in listOf(.24f, .45f, .91f, .36f, .7f, .45f, .15f, .4f)) sample(3, level)
            },
            OverlayBar(context, false).apply { busy("Transcribing…") {} },
            OverlayBar(context, false).apply { busy("Editing…") {} },
            OverlayBar(context, false).apply { ready(null, {}, {}, {}) },
            OverlayBar(context, false).apply { ready("Field changed", {}, {}, {}) }
        )
        val bitmap = Bitmap.createBitmap(context.dp(320), context.dp(84 * states.size), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(paper)
        states.forEachIndexed { index, bar ->
            bar.fit()
            assertTrue(bar.width <= context.dp(308))
            for (i in 0 until bar.childCount) assertTrue(bar.getChildAt(i).right <= bar.width)
            canvas.save()
            canvas.translate((bitmap.width - context.dp(6) - bar.width).toFloat(), context.dp(index * 84 + 8).toFloat())
            bar.draw(canvas)
            canvas.restore()
        }
        val file = File("build/test-screens/overlay.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun composingIsOneWayAndOnlyAvailableInExpandedTapRecording() {
        for (onLeft in listOf(true, false)) {
            var selected = false
            val held = OverlayBar(context, onLeft).apply {
                val button = idle(compact = true, dot = true) {}
                assertNull(find("Compose"))
                holding(button)
                fit()
            }
            assertNull(held.find("Compose"))
            val tap = OverlayBar(context, onLeft).apply {
                recording({}, {}, { selected = true }, null)
                fit()
            }
            val spark = tap.find("Compose")!!
            assertEquals(context.dp(48), spark.width)
            assertEquals(context.dp(48), spark.height)
            assertTrue(spark.performClick())
            assertTrue(selected)
            val composing = OverlayBar(context, onLeft).apply {
                recording({}, {}, null, R.string.compose_mode)
                fit()
            }
            assertNull(composing.find("Stop and insert"))
            assertNotNull(composing.find("Stop and review"))
            assertTrue(composing.find("Compose")!!.isSelected)
            assertFalse(composing.find("Compose")!!.isClickable)
        }
    }

    @Test fun longDraftScrollsInsideTheAvailableSpaceEvenAfterWindowRemeasurement() {
        val pair = DraftPair(Draft("en", "Can we move our meeting to Friday at noon?"),
            Draft("es", "Second language. ".repeat(65)))
        val draft = WritingDraft(context, pair)
        val bar = OverlayBar(context, false).apply {
            review(context.draftReview(draft, {}, {}, onInsert = {}, overlay = true))
            boundReview(context.dp(308), context.dp(420))
            fit()
        }
        assertEquals(context.dp(308), bar.width)
        val scroll = bar.getChildAt(0) as ScrollView
        val image = Bitmap.createBitmap(bar.width, bar.height, Bitmap.Config.ARGB_8888)
        bar.draw(Canvas(image))
        val file = File("build/test-screens/overlay-draft.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bar.find("Spanish")!!.performClick()
        bar.fit()
        assertEquals(context.dp(420), bar.height)
        assertTrue(scroll.canScrollVertically(1))
        bar.boundReview(context.dp(308), context.dp(140))
        bar.fit()
        assertEquals(context.dp(140), bar.height)
        assertTrue(scroll.canScrollVertically(1))
    }
}
