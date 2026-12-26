package app.sesle

import android.Manifest
import android.accessibilityservice.InputMethod
import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.TextAttribute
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

/** The Binder bridge is simulated. commitText is exercised against an Android EditText. */
@Implements(InputMethod.AccessibilityInputConnection::class)
class EditorBridge {
    companion object { var realField: InputConnection? = null }
    @Implementation
    fun commitText(text: CharSequence, cursor: Int, attributes: TextAttribute?) {
        check(realField!!.commitText(text, cursor))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [EditorBridge::class])
class OverlayTest {
    private val controller by lazy { Robolectric.buildService(DictationService::class.java).create() }
    private val service get() = controller.get()
    private val app get() = RuntimeEnvironment.getApplication()
    private val window by lazy { AccessibilityWindowInfo.obtain() }
    private val keyboard by lazy { AccessibilityWindowInfo.obtain() }
    private val method by lazy { service.onCreateInputMethod() }
    private val field by lazy { EditText(app).apply { setText("One  three"); setSelection(4) } }
    private val info by lazy { EditorInfo() }

    @Before fun connectEditor() {
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        Preferences(app).consent = true
        app.getSharedPreferences("local", Context.MODE_PRIVATE).edit().putString("secret", "fixture").apply()
        shadowOf(window).apply { setId(40); setFocused(true); setType(AccessibilityWindowInfo.TYPE_APPLICATION) }
        shadowOf(keyboard).apply {
            setId(41)
            setType(AccessibilityWindowInfo.TYPE_INPUT_METHOD)
            setBoundsInScreen(Rect(0, 720, 720, 1440))
        }
        shadowOf(service).setWindows(listOf(window, keyboard))
        ReflectionHelpers.setField(service, "mInputMethod", method)
        val remoteType = Class.forName("com.android.internal.inputmethod.RemoteAccessibilityInputConnection")
        ReflectionHelpers.setField(method, "mStartedInputConnection", Shadow.newInstanceOf(remoteType))
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
        EditorBridge.realField = field.onCreateInputConnection(info)
        info.packageName = "example.notes"
        info.fieldId = 5
        info.initialSelStart = 4
        info.initialSelEnd = 4
        ReflectionHelpers.setField(method, "mInputEditorInfo", info)
        method.onStartInput(info, false)
        advance()
        assertNotNull(startTarget())
        assertNotNull(bubble())
    }

    @After fun disconnectEditor() {
        EditorBridge.realField = null
        controller.destroy()
    }

    private fun advance() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
    private fun startTarget(): Target? = ReflectionHelpers.callInstanceMethod(service, "target")
    private fun bubble(): OverlayBar? = ReflectionHelpers.getField(service, "bubble")
    private fun View.find(name: String): View? {
        if (contentDescription == name || (this as? TextView)?.text == name) return this
        if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).find(name)?.let { return it }
        return null
    }

    private fun preview() {
        ReflectionHelpers.setField(service, "writingTarget", startTarget())
        service.composed(DraftPair(Draft("en", "first choice"), Draft("fr", "other choice")))
    }

    @Test fun lateComposeTapCannotFallBackToOrdinaryInsertion() {
        ReflectionHelpers.setField(service, "original", startTarget())
        service.phaseChanged(Phase.RECORDING)
        service.meter(12, .3f)
        // The UI still displays the action, but the recorder has no active session.
        bubble()!!.find("Compose")!!.performClick()
        assertNull(ReflectionHelpers.getField<Target?>(service, "original"))
        assertNull(bubble())
        assertEquals("One  three", field.text.toString())
    }

    @Test fun reviewWaitsForExplicitInsertOfTheSelectedLanguageAndNeverRetries() {
        val mic = bubble()!!.getChildAt(0)
        val actions = mic.createAccessibilityNodeInfo().actionList
        assertTrue(actions.any { it.id == R.id.overlay_compose && it.label == "Start composing" })
        preview()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        val bar = bubble()!!
        assertTrue(bar.isReview)
        assertEquals("One  three", field.text.toString())
        assertTrue(bar.find("French")!!.performClick())
        assertNotNull(bar.find("other choice"))
        val insert = bar.find("Insert")!!
        insert.performClick()
        insert.performClick()
        advance()
        assertEquals("One other choice three", field.text.toString())
        assertTrue(bubble()!!.isIdle)
    }

    @Test fun movingTheCursorAndReturningPermanentlyDisablesDraftInsertion() {
        preview()
        val staleButton = bubble()!!.find("Insert")!!
        method.onUpdateSelection(4, 4, 0, 0, -1, -1)
        method.onUpdateSelection(0, 0, 4, 4, -1, -1)
        staleButton.performClick() // Before the delayed window refresh.
        advance()
        assertEquals("One  three", field.text.toString())
        assertNull(bubble()!!.find("Insert"))
        assertNotNull(bubble()!!.find("Copy"))
        assertNotNull(bubble()!!.find("Revise"))
        method.onFinishInput()
        assertNull(bubble())
        assertNull(ReflectionHelpers.getField<Any?>(service, "draft"))
    }

    @Test fun cancelAndFailureRestoreTheSelectedDraftButFocusLossDiscardsIt() {
        preview()
        bubble()!!.find("French")!!.performClick()
        service.phaseChanged(Phase.RECORDING)
        service.meter(0, .04f)
        assertNotNull(bubble()!!.find("Revise"))
        assertNotNull(bubble()!!.find("Stop and review"))
        bubble()!!.find(service.getString(R.string.overlay_cancel))!!.performClick()
        assertNotNull(bubble()!!.find("other choice"))
        service.phaseChanged(Phase.FORMATTING)
        service.failed("Sample error")
        assertNotNull(bubble()!!.find("other choice"))
        val insert = bubble()!!.find("Insert")!!
        method.onStartInput(info, false)
        insert.performClick()
        advance()
        assertTrue(bubble()!!.isIdle)
        assertEquals("One  three", field.text.toString())
        assertNull(ReflectionHelpers.getField<Any?>(service, "draft"))
    }

    @Test fun rotatedProviderKeyInvalidatesAnOpenDraftBeforeInsertion() {
        preview()
        app.getSharedPreferences("local", Context.MODE_PRIVATE).edit().putString("iv", "rotated").apply()
        bubble()!!.find("Insert")!!.performClick()
        assertNull(ReflectionHelpers.getField<Any?>(service, "draft"))
        assertEquals("One  three", field.text.toString())
    }

    @Test fun originalInputIsPreservedAndSubsequentFocusChangeBlocksWrites() {
        val options = BubblePolicy(app)
        shadowOf(service).setWindows(listOf(window))
        assertNull(startTarget())
        options.keyboardRequired = false
        assertNotNull(startTarget())
        DictationService.pauseBubble(app)
        advance()
        assertTrue(DictationService.isSnoozed(app))
        assertNull(startTarget())
        assertNull(bubble())
        DictationService.resumeBubble(app)
        advance()
        assertNotNull(bubble())
        options.hide("example.notes")
        assertNull(startTarget())
        options.restore("example.notes")
        options.keyboardRequired = true
        shadowOf(service).setWindows(listOf(window, keyboard))
        assertNotNull(startTarget())
        ReflectionHelpers.setField(service, "original", startTarget())
        service.finished(Transcript("two"))
        assertEquals("One two three", field.text.toString())
        ReflectionHelpers.setField(service, "original", startTarget())
        method.onUpdateSelection(4, 4, 0, 0, -1, -1)
        service.finished(Transcript("wrong place"))
        assertEquals("One two three", field.text.toString())
        // A password field must immediately clear even the pending copy affordance.
        assertNotNull(bubble())
        info.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        method.onStartInput(info, false)
        advance()
        assertNull(startTarget())
        assertNull(bubble())
        assertNull(ReflectionHelpers.getField<Any?>(service, "result"))
    }
}
