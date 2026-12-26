package app.sesle

import android.Manifest
import android.content.ClipboardManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.graphics.Rect
import android.view.WindowInsets
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import app.sesle.speech.Draft
import app.sesle.speech.DraftPair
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

    private class Recording(val listener: Listener) : RecordingControls {
        var cancelled = false
        var revision: DraftPair? = null
        override fun startCompose(previous: DraftPair?) {
            revision = previous
            start(null)
        }
        override fun start(packageName: String?) {
            assertNull(packageName)
            listener.phaseChanged(Phase.RECORDING)
            for (sample in listOf(.2f, .48f, .14f, .9f, .28f, .75f, .5f, .14f)) listener.meter(14, sample)
        }
        override fun stop() = listener.phaseChanged(Phase.TRANSCRIBING)
        override fun cancel() {
            cancelled = true
            listener.phaseChanged(Phase.IDLE)
        }
        fun finish(text: String, raw: Boolean = false) {
            listener.phaseChanged(Phase.IDLE)
            listener.finished(Transcript(text, rawFallback = raw))
        }
    }

    private val sessions = mutableListOf<Recording>()
    private fun setUpVoice(ready: Boolean = true) {
        if (ready) {
            home.getSharedPreferences("local", 0).edit().putString("secret", "simulated").apply()
            shadowOf(home.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        }
        home.archive = JournalScreens(home, { Recording(it).also(sessions::add) }) { update, reply ->
            reply(runCatching { update(data).also { data = it } })
        }
        tab("library")
        page.tap("Notes")
        page.tap("New note")
    }

    @Test fun twoLanguageDraftRevisesWithoutReplacingTheSelectionUntilRequested() {
        setUpVoice()
        text.setText("Keep this ending.")
        text.setSelection(5, 9)
        val editor = sheet
        val field = text
        sheet.tap("Compose")
        sheet.tap("Start composing")
        editor.tap("Stop and review")
        val initial = DraftPair(Draft("en", "one"), Draft("es", "uno"))
        sessions.last().listener.composed(initial)
        assertEquals("Keep this ending.", field.text.toString())
        shadowOf(Looper.getMainLooper()).idle()
        sheet.tap("Spanish")
        sheet.tap("Copy")
        assertEquals("uno", home.getSystemService(ClipboardManager::class.java).primaryClip!!
            .getItemAt(0).text.toString())
        sheet.tap("Revise")
        assertEquals(initial, sessions.last().revision)
        editor.tap("Stop and review")
        val update = DraftPair(Draft("en", "two"), Draft("es", "dos"))
        sessions.last().listener.composed(update)
        assertNotNull(sheet.find("dos"))
        sheet.tap("Undo last revision")
        assertNotNull(sheet.find("uno"))
        sheet.tap("Revise")
        editor.tap("Cancel")
        assertNotNull(sheet.find("uno"))
        sheet.tap("Revise")
        sessions.last().listener.failed("Connection interrupted")
        assertNotNull(sheet.find("uno"))
        sheet.tap("Revise")
        editor.tap("Stop and review")
        sessions.last().listener.composed(update)
        assertEquals("Keep this ending.", field.text.toString())
        shadowOf(Looper.getMainLooper()).idle()
        sheet.tap("Copy both")
        assertEquals("two\n\ndos", home.getSystemService(ClipboardManager::class.java).primaryClip!!
            .getItemAt(0).text.toString())
        sheet.tap("Insert")
        assertEquals("Keep dos ending.", field.text.toString())
        assertTrue(data.notes.isEmpty())
        editor.tap("Save")
        assertEquals("Keep dos ending.", data.notes.single().text)
    }

    @Test fun composeNeverInsertsOrPersistsARequestAndRejectsChangesOfConnection() {
        setUpVoice()
        val original = text
        val editor = sheet
        sheet.tap("Compose")
        sheet.tap("Start composing")
        sessions.last().finish("A writing request")
        assertEquals("", original.text.toString())
        editor.tap("Stop and review")
        sessions.last().listener.composed(DraftPair(Draft("en", "A draft.")))
        val model = WritingDraft(home, DraftPair(Draft("en", "Old draft.")))
        assertTrue(model.valid(home))
        home.prefs.model = app.sesle.speech.Model.FULL
        assertFalse(model.valid(home))
        sheet.tap("Revise")
        assertEquals(1, sessions.size)
        sheet.tap("Close")
        assertEquals("", original.text.toString())
        assertTrue(data.notes.isEmpty())
        assertTrue(data.history.isEmpty())
    }

    @Test fun noteMicInsertsReplacesAndAppendsOnlyAfterStopAndSavesExplicitly() {
        setUpVoice()
        assertFalse(home.prefs.consent)
        sheet.tap("Dictate note")
        assertFalse(text.isEnabled)
        assertFalse(sheet.find("Save")!!.isEnabled)
        sheet.tap("Stop and insert")
        assertNotNull(sheet.find("Transcribing…"))
        sessions.last().listener.phaseChanged(Phase.FORMATTING)
        sessions.last().finish("Bring red apples.")
        assertTrue(text.isEnabled)
        assertTrue(data.notes.isEmpty())
        text.setSelection(6, 9)
        sheet.tap("Dictate note")
        sheet.tap("Stop and insert")
        sessions.last().finish("green")
        assertEquals("Bring green apples.", text.text.toString())
        assertEquals(11, text.selectionStart)
        text.setSelection(text.length())
        sheet.tap("Dictate note")
        sheet.tap("Stop and insert")
        sessions.last().finish("Buy tea.")
        sheet.tap("Save")
        assertEquals("Bring green apples. Buy tea.", data.notes.single().text)
        page.tap(data.notes.single().text)
        sheet.tap("Dictate note")
        sheet.tap("Stop and insert")
        sessions.last().finish("Then walk home.")
        sheet.tap("Save")
        assertEquals("Bring green apples. Buy tea. Then walk home.", data.notes.single().text)
    }

    @Test fun cancellationBackgroundAndOldCallbacksNeverReplaceDraftOrNewSession() {
        setUpVoice()
        text.setText("Keep this.")
        text.setSelection(text.length())
        sheet.tap("Pin to top")
        sheet.tap("Dictate note")
        val stale = sessions.single()
        sheet.tap("Cancel")
        assertTrue(stale.cancelled)
        sheet.tap("Dictate note")
        stale.finish("Wrong session.")
        assertFalse(text.isEnabled)
        outsideTap()
        assertTrue(sessions.last().cancelled)
        assertTrue(text.isEnabled)
        assertEquals("Keep this.", text.text.toString())
        sheet.tap("Dictate note")
        sheet.tap("Stop and insert")
        controller.pause().stop()
        assertTrue(sessions.last().cancelled)
        controller.restart().start().resume()
        sessions.last().finish("Wrong draft.")
        assertEquals("Keep this.", text.text.toString())
        sheet.tap("Dictate note")
        sessions.last().listener.failed("Network error")
        assertTrue(text.isEnabled)
        sheet.tap("Save")
        assertEquals("Keep this.", data.notes.single().text)
        assertTrue(data.notes.single().pinned)
        page.tap("New note")
        sessions.last().finish("Wrong note.")
        assertEquals("", text.text.toString())
    }

    @Test fun setupAndPermissionPromptsKeepTheExistingEditorAndNeverStartRecording() {
        setUpVoice(ready = false)
        text.setText("Draft")
        text.setSelection(2)
        val editor = ShadowDialog.getLatestDialog()
        sheet.tap("Dictate note")
        assertNotNull(sheet.find("Groq API key"))
        sheet.tap("Close")
        assertTrue(editor.isShowing)
        val previous = editor.window!!.decorView
        home.getSharedPreferences("local", 0).edit().putString("secret", "simulated").apply()
        previous.tap("Dictate note")
        assertTrue(editor.isShowing)
        assertEquals("Draft", (previous.find("Write a note…") as EditText).text.toString())
        assertEquals(2, (previous.find("Write a note…") as EditText).selectionStart)
        assertTrue(sessions.isEmpty())
    }

    @Test fun rawResultRequiresConfirmationAndPreservesOriginalTextOnCancel() {
        setUpVoice()
        val original = sheet
        text.setText("Meeting")
        text.setSelection(7)
        sheet.tap("Dictate note")
        sessions.last().finish("tomorrow", raw = true)
        assertEquals("Meeting", (original.find("Write a note…") as EditText).text.toString())
        sheet.tap("Cancel")
        original.tap("Dictate note")
        sessions.last().finish("today", raw = true)
        sheet.tap("Insert text")
        assertEquals("Meeting today", (original.find("Write a note…") as EditText).text.toString())
    }

    @Test fun rotationRetainsInMemoryDraftSelectionAndPinButCancelsMicrophone() {
        setUpVoice()
        text.setText("Draft phrase")
        text.setSelection(6, 12)
        sheet.tap("Pin to top")
        sheet.tap("Dictate note")
        controller.recreate()
        assertTrue(sessions.single().cancelled)
        assertEquals("Draft phrase", text.text.toString())
        assertEquals(6, text.selectionStart)
        assertEquals(12, text.selectionEnd)
        assertTrue((sheet.find("Pin to top") as CompoundButton).isChecked)
        assertTrue(text.isEnabled)
        assertNotNull(sheet.find("Dictate note"))
    }

    @Test @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun editorControlsRemainVisibleWithKeyboardAndLongText() {
        setUpVoice()
        fun captureEditor(name: String, width: Int, height: Int, target: String) {
            val card = sheet.findViewWithTag<View>("sesle-sheet")
            val w = home.dp(width)
            val fullWidth = w + home.dp(16)
            val fullHeight = home.dp(850)
            val root = sheet.findViewWithTag<ViewGroup>("sesle-sheet-root")
            val keyboard = fullHeight - home.dp(height + 16)
            root.dispatchApplyWindowInsets(WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboard))
                .setVisible(WindowInsets.Type.ime(), true).build())
            sheet.measure(View.MeasureSpec.makeMeasureSpec(fullWidth, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(fullHeight, View.MeasureSpec.EXACTLY))
            sheet.layout(0, 0, fullWidth, fullHeight)
            assertTrue("$name: editor overlaps keyboard", card.bottom <= fullHeight - keyboard)
            val scroll = sheet.findViewWithTag<android.widget.ScrollView>("sesle-sheet-scroll")
            scroll.scrollTo(0, scroll.getChildAt(0).height)
            var button = checkNotNull(sheet.find(target))
            while (!button.isClickable) button = button.parent as View
            val bounds = Rect()
            button.getDrawingRect(bounds)
            root.offsetDescendantRectToMyCoords(button, bounds)
            assertTrue("$name: $target is outside the window at $bounds",
                Rect(0, 0, fullWidth, fullHeight - keyboard).contains(bounds))
            assertTrue("$name: $target is disabled", button.isEnabled)
            assertTrue("$name: $bounds", bounds.height() >= home.dp(48))
            assertTrue("$name: $bounds", bounds.width() >= home.dp(48))
            assertTrue(scroll.height >= home.dp(48))
            val bitmap = Bitmap.createBitmap(w, card.height, Bitmap.Config.ARGB_8888)
            card.draw(Canvas(bitmap))
            val file = File("build/test-screens/note-$name.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
        captureEditor("ready", 374, 820, "Dictate note")
        sheet.tap("Dictate note")
        captureEditor("recording", 374, 820, "Stop and insert")
        sheet.tap("Stop and insert")
        sessions.last().finish("Book club on Friday at six.")
        captureEditor("result", 374, 820, "Dictate note")
        text.setText("Long note. ".repeat(200))
        captureEditor("compact", 304, 274, "Dictate note")
        sheet.tap("Dictate note")
        captureEditor("compact-recording", 304, 274, "Stop and insert")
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
