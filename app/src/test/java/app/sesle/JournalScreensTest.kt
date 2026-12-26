package app.sesle

import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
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
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "en-w390dp-h850dp-xhdpi")
class JournalScreensTest {
    private lateinit var controller: ActivityController<MainActivity>
    private val home get() = controller.get()
    private val page get() = home.window.decorView
    private val sheet get() = ShadowDialog.getLatestDialog().window!!.decorView
    private val text get() = sheet.find("Write a note…") as EditText
    private val search get() = page.find("Search text") as EditText
    private var data = JournalState()
    private var requests = 0

    @Before fun setUp() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        home.archive = JournalScreens(home) { update, reply ->
            requests++
            reply(runCatching { update(data).also { data = it } })
        }
    }

    @After fun tearDown() {
        controller.pause().stop().destroy()
    }

    private fun View.find(text: String): View? {
        if (isAccessibilityHeading || visibility != View.VISIBLE) return null
        if (contentDescription == text || (this as? TextView)?.text?.toString() == text ||
            (this as? EditText)?.hint?.toString() == text) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).find(text)?.let { return it }
        return null
    }

    private fun tab(name: String) {
        val tab = checkNotNull(page.findViewWithTag<View>("sesle-tab-$name")) { name }
        assertTrue(tab.isEnabled && tab.performClick())
    }

    private fun View.tap(text: String) {
        var target = checkNotNull(find(text)) { text }
        while (!target.isClickable) target = target.parent as View
        assertTrue(text, target.isEnabled)
        if (target is CompoundButton) {
            val previous = target.isChecked
            target.performClick()
            assertNotEquals(text, previous, target.isChecked)
        } else assertTrue(text, target.performClick())
    }

    private fun outsideTap() {
        sheet.findViewWithTag<View>("sesle-sheet-root").performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun cancellingOutsideTapCloseAndBackPreservesEditsAndPin() {
        tab("library")
        assertNotNull(page.find("Your next dictation will appear here."))
        page.tap("Notes")
        page.tap("New note")
        assertFalse(text.isSaveEnabled)
        text.setText("Friday design review")
        sheet.tap("Pin to top")
        outsideTap()
        sheet.tap("Cancel")
        assertEquals("Friday design review", text.text.toString())
        sheet.tap("Close")
        sheet.tap("Cancel")
        sheet.tap("Back")
        sheet.tap("Cancel")
        sheet.tap("Save")
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
        assertTrue(data.notes.single().pinned)
        assertEquals("Friday design review", data.notes.single().text)
        search.setText("Tuesday")
        assertNotNull(page.find("No matching text"))
        search.setText("FRIDAY")
        page.tap("Friday design review")
        text.setText("Monday design review")
        sheet.tap("Delete text")
        sheet.tap("Cancel")
        assertEquals("Monday design review", text.text.toString())
        sheet.tap("Save")
        assertEquals("Monday design review", data.notes.single().text)
        assertEquals("FRIDAY", search.text.toString())
        page.tap("Clear search")
        assertNotNull(page.find("Monday design review"))
    }

    @Test fun historyStartsOnAndCanBeDisabledAndReenabledIndependently() {
        data = data.record("Before disabling", 2, System.currentTimeMillis())
        tab("library")
        assertTrue(data.historyEnabled)
        assertNotNull(page.find("Before disabling"))
        page.tap("Manage history")
        sheet.tap("Turn off and clear")
        assertTrue(data.historyEnabled)
        sheet.tap("Cancel")
        assertNotNull(sheet.find("Clear history"))
        sheet.tap("Turn off and clear")
        sheet.tap("Turn off and clear")
        data = JournalState.decode(data.encode())
        assertFalse(data.historyEnabled)
        assertTrue(data.history.isEmpty())
        assertNotNull(page.find("History is off. New dictations will not appear here."))
        page.tap("Enable history")
        assertFalse(data.historyEnabled)
        sheet.tap("Enable history")
        assertTrue(data.historyEnabled)
        page.tap("Dictation stats")
        sheet.tap("Pause counting")
        assertFalse(data.countEnabled)
        data = data.record("Keep this", 3, System.currentTimeMillis())
        assertEquals(2L, data.words)
        sheet.tap("Back")
        assertNotNull(page.find("Keep this"))
    }

    @Test fun copyUsesFullTextAndNestedNoteReturnsToItsActualCaller() {
        val transcript = "A long transcript. ".repeat(50)
        data = data.record(transcript, 30, System.currentTimeMillis())
        tab("library")
        page.tap("Copy")
        val clip = home.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertEquals(transcript, clip.getItemAt(0).text.toString())
        assertNotNull(page.find("Copied"))
        page.tap(transcript.take(380))
        assertNotNull(sheet.find(transcript))
        sheet.tap("Save as note")
        sheet.tap("Back")
        assertNotNull(sheet.find(transcript))
        sheet.tap("Save as note")
        sheet.tap("Save")
        assertEquals(transcript, data.notes.single().text)
        assertNotNull(sheet.find(transcript))
        sheet.tap("Close")
        page.tap("Notes")
        assertNotNull(page.find(transcript.take(380)))
        tab("dictate")
        home.saveNote("A second note")
        sheet.tap("Save")
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
        assertEquals(2, data.notes.size)
        assertNull(page.find("New note"))
        tab("library")
        assertNotNull(page.find("A second note"))
    }

    @Test fun sectionSearchAndPageSizeSurviveNavigationAndReadOnlyDetailsDoNotReload() {
        repeat(16) { data = data.record("Review number $it", 1, 1700000000000L + it) }
        data = data.save("Planning", null, false, 1700000000000L)
        tab("library")
        assertFalse(search.isSaveEnabled)
        search.setText("REVIEW")
        assertNull(page.find("Review number 0"))
        page.tap("Show more")
        page.tap("Review number 0")
        val before = requests
        sheet.tap("Back")
        assertEquals(before, requests)
        assertNotNull(page.find("Review number 0"))
        page.tap("Notes")
        search.setText("Plan")
        tab("dictate")
        tab("library")
        assertEquals("Plan", search.text.toString())
        page.tap("History")
        assertEquals("REVIEW", search.text.toString())
        assertNotNull(page.find("Review number 0"))
    }

    @Test fun delayedArchiveReadsCannotPopulateAnotherPageOrReplaceANewerResult() {
        val pending = mutableListOf<(Result<JournalState>) -> Unit>()
        home.archive = JournalScreens(home) { _, reply -> pending.add(reply) }
        tab("library")
        tab("dictate")
        pending.removeAt(0)(Result.success(data.record("Stale", 1, 1)))
        assertNull(page.find("Stale"))
        tab("library")
        tab("dictate")
        tab("library")
        pending.removeAt(pending.lastIndex)(Result.success(data.record("Fresh", 1, 1)))
        pending.removeAt(0)(Result.success(data.record("Stale", 1, 1)))
        assertNull(page.find("Stale"))
        assertNotNull(page.find("Fresh"))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun libraryPreviews() {
        val time = 1700000000000L
        data = data.record("Add oat milk, tomatoes and fresh basil to the shopping list.", 7, time)
            .record("Please move our design review to Thursday afternoon.", 5, time + 3600000)
            .record("I’m on my way. See you in ten minutes!", 4, time + 7200000)
            .save("Book club · Friday at six", null, true, time)
            .save("Review the launch notes and share the latest draft with the team.", null, false, time + 3600000)
            .save("Market list\nOat milk, tomatoes, fresh basil", null, false, time + 7200000)
        tab("library")
        assertNotNull(page.find("Manage history"))
        capture("history")
        page.tap("Notes")
        assertNotNull(page.find("New note"))
        capture("notes")
    }

    private fun capture(name: String) {
        val width = home.dp(390)
        val height = home.dp(850)
        page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        page.layout(0, 0, width, height)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        page.draw(Canvas(bitmap))
        val file = File("build/test-screens/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
