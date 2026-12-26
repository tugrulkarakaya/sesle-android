package app.sesle

import android.Manifest
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.TextView
import app.sesle.speech.Draft
import app.sesle.speech.DraftPair
import app.sesle.speech.Model
import app.sesle.speech.Transcript
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w390dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ComposeHomeTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val home get() = controller.get()
    private val screen get() = home.window.decorView
    private val mode get() = screen.findViewWithTag<View>("sesle-recording-mode")
    private val secure get() = home.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
    private val drafts = DraftPair(
        Draft("en", "Hi team, can we move our meeting to Friday?"),
        Draft("es", "Hola, ¿podemos pasar la reunión al viernes?")
    )

    @Before fun setup() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        // This is a presence marker only. No IV or usable credential exists for a request.
        home.getSharedPreferences("local", 0).edit().putString("secret", "simulated").apply()
        shadowOf(home.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        home.drawPage()
    }

    @After fun close() { controller.pause().stop().destroy() }

    private fun capture(name: String, vararg actions: Int) {
        val config = home.resources.configuration
        val w = home.dp(config.screenWidthDp)
        val h = home.dp(config.screenHeightDp)
        screen.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        screen.layout(0, 0, w, h)
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            screen.draw(Canvas(image))
            val file = File("build/test-screens/compose-$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { image.recycle() }
        val occupied = mutableListOf<Rect>()
        for (id in actions) {
            val label = home.getString(id)
            val target = generateSequence(screen.find(label)) { it.parent as? View }
                .first { it.isClickable }
            val rect = Rect()
            assertTrue(label, target.isEnabled && target.isShown && target.getGlobalVisibleRect(rect))
            assertTrue(label, rect.width() >= home.dp(48) && rect.height() >= home.dp(48))
            assertFalse(label, occupied.any { Rect.intersects(it, rect) })
            occupied.add(rect)
        }
    }

    @Test fun compositionIsExplicitAndSeparateFromTheLastDictation() {
        val plain = "Keep my dictation."
        home.finished(Transcript(plain))
        assertTrue(mode.find("Dictate")!!.isSelected)
        assertNotNull(screen.find("Smart editing"))
        assertNotNull(screen.find("Auto"))
        mode.tap("Compose")
        assertTrue(secure)
        assertTrue(mode.find("Compose")!!.isSelected)
        assertNull(screen.find(plain))
        assertNull(screen.find("Smart editing"))
        assertNotNull(screen.find(home.getString(R.string.compose_bubble)))
        capture("ready", R.string.compose_mode, R.string.compose_start)
        home.phaseChanged(Phase.RECORDING)
        home.meter(27, .57f)
        capture("recording", R.string.compose_stop, R.string.home_cancel)
        assertFalse(mode.isShown)
        home.phaseChanged(Phase.FORMATTING)
        assertNotNull(screen.find("Writing…"))
        home.phaseChanged(Phase.IDLE)
        home.composed(drafts)
        assertNull(screen.find("Insert"))
        assertFalse(screen.find(drafts.first.text)!!.isSaveEnabled)
        capture("result", R.string.compose_revise, R.string.journal_save_as_note, R.string.home_copy, R.string.compose_new)
        screen.tap("Spanish")
        controller.recreate()
        assertTrue(secure)
        assertNotNull(screen.find(drafts.second!!.text))
        mode.tap("Dictate")
        assertNull(screen.find(drafts.second!!.text))
        assertNotNull(screen.find(plain))
        mode.tap("Compose")
        screen.tap("Copy")
        assertEquals(drafts.second!!.text, home.getSystemService(ClipboardManager::class.java)
            .primaryClip!!.getItemAt(0).text.toString())
        screen.tap("Save as note")
        val sheet = ShadowDialog.getLatestDialog().window!!.decorView
        assertTrue(sheet.find(drafts.second!!.text) is EditText)
        sheet.tap("Close")
        screen.tap("Close")
        assertNull(screen.find(drafts.second!!.text))
        assertNotNull(screen.find("Start composing"))
        mode.tap("Dictate")
        assertFalse(secure)
        assertNotNull(screen.find(plain))
    }

    @Test fun cancellingRevisionOrFreshRecordingPreservesTheSelectedDraft() {
        mode.tap("Compose")
        home.composed(drafts)
        screen.tap("Spanish")
        for (action in listOf("Revise", "New draft")) {
            screen.tap(action)
            assertNotNull(screen.find("Stop and review"))
            assertEquals(action == "Revise", screen.find("Revising draft")?.isShown == true)
            screen.tap("Cancel")
            assertNotNull(screen.find(drafts.second!!.text))
        }
        home.failed("Network unavailable")
        assertNotNull(screen.find("Network unavailable"))
        assertNotNull(screen.find(drafts.second!!.text))
        screen.tap("Dismiss alert")
        assertNotNull(screen.find(drafts.second!!.text))
    }

    @Test fun changingTheProviderInSettingsClearsTheDraftEvenWithEditingOff() {
        home.prefs.cleanup = false
        home.drawPage()
        mode.tap("Compose")
        home.composed(drafts)
        home.selectPage(Page.SETTINGS)
        home.getSharedPreferences("local", 0).edit().putString("workerSecret", "simulated")
            .putString("workerUrl", "https://worker.example.org")
            .putString("workerV2Model", Model.SCRIBE.name).apply()
        home.prefs.model = Model.SCRIBE
        home.drawPage()
        home.selectPage(Page.DICTATE)
        assertNull(screen.find(drafts.first.text))
        val provider = home.getString(R.string.compose_provider, "Cloudflare Workers AI")
        assertTrue(screen.hasTextContaining(provider))
        assertTrue(screen.hasTextContaining("Cloudflare"))
        home.prefs.model = Model.TURBO
        home.drawPage()
        assertNull(screen.find(drafts.first.text))
    }

    private fun View.hasTextContaining(value: String): Boolean {
        if (this is TextView && text.toString().contains(value)) return true
        return this is ViewGroup && (0 until childCount).any { getChildAt(it).hasTextContaining(value) }
    }

    @Config(qualifiers = "tr-w320dp-h640dp-xhdpi")
    @Test fun compactLocalizedRecorderAndReview() {
        mode.tap(home.getString(R.string.compose_mode))
        capture("compact", R.string.compose_mode, R.string.compose_start)
        home.composed(drafts)
        capture("compact-result", R.string.compose_revise, R.string.home_copy, R.string.compose_new)
    }
}
