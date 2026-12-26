package app.sesle

import android.Manifest
import android.accessibilityservice.InputMethod
import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.text.InputType
import android.view.accessibility.AccessibilityWindowInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.TextAttribute
import android.widget.EditText
import android.widget.LinearLayout
import app.sesle.speech.Transcript
import org.junit.Assert.*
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
    @Test fun originalInputIsPreservedAndSubsequentFocusChangeBlocksWrites() {
        val controller = Robolectric.buildService(DictationService::class.java).create()
        val service = controller.get()
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(Manifest.permission.RECORD_AUDIO)
        Preferences(app).consent = true
        app.getSharedPreferences("local", Context.MODE_PRIVATE).edit().putString("secret", "fixture").apply()
        val window = AccessibilityWindowInfo.obtain()
        val keyboard = AccessibilityWindowInfo.obtain()
        shadowOf(window).apply { setId(40); setFocused(true); setType(AccessibilityWindowInfo.TYPE_APPLICATION) }
        shadowOf(keyboard).apply {
            setId(41)
            setType(AccessibilityWindowInfo.TYPE_INPUT_METHOD)
            setBoundsInScreen(Rect(0, 720, 720, 1440))
        }
        shadowOf(service).setWindows(listOf(window, keyboard))
        val method = service.onCreateInputMethod()
        ReflectionHelpers.setField(service, "mInputMethod", method)
        val remoteType = Class.forName("com.android.internal.inputmethod.RemoteAccessibilityInputConnection")
        ReflectionHelpers.setField(method, "mStartedInputConnection", Shadow.newInstanceOf(remoteType))
        ReflectionHelpers.callInstanceMethod<Unit>(service, "onServiceConnected")
        val field = EditText(app).apply { setText("One  three"); setSelection(4) }
        val info = EditorInfo()
        EditorBridge.realField = field.onCreateInputConnection(info)
        info.packageName = "example.notes"
        info.fieldId = 5
        info.initialSelStart = 4
        info.initialSelEnd = 4
        ReflectionHelpers.setField(method, "mInputEditorInfo", info)
        method.onStartInput(info, false)
        fun advance() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))
        fun startTarget(): Target? = ReflectionHelpers.callInstanceMethod(service, "target")
        fun bubble(): LinearLayout? = ReflectionHelpers.getField(service, "bubble")
        try {
            advance()
            assertNotNull(startTarget())
            assertNotNull(bubble())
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
        } finally {
            EditorBridge.realField = null
            controller.destroy()
        }
    }
}
