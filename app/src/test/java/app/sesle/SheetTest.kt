package app.sesle

import android.app.Dialog
import android.view.ViewGroup
import app.sesle.speech.Model
import org.robolectric.shadows.ShadowDialog
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w384dp-h824dp-xhdpi")
class SheetTest {
    private fun Dialog.view(tag: String) = window!!.decorView.findViewWithTag<View>("sesle-sheet$tag")

    private fun Dialog.fit(ime: Int, navigation: Int, width: Int = 384, height: Int = 824) {
        val w = context.dp(width)
        val h = context.dp(height)
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, context.dp(36), 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, context.dp(navigation)))
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, context.dp(ime)))
            .setVisible(WindowInsets.Type.ime(), ime > 0)
            .build()
        val root = view("-root")
        root.dispatchApplyWindowInsets(insets)
        root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, w, h)
        val sheet = view("")
        assertEquals(context.dp(height - maxOf(ime, navigation) - 8), sheet.bottom)
        assertTrue(sheet.top >= context.dp(36 + 8))
        assertEquals(context.dp(minOf(width - 16, 500)), sheet.width)
    }

    /** Include the bottom padding in the scroll range, not in the space occupied by the system bars. */
    private fun Dialog.assertEntireButtonReachable(button: View) {
        val scroll = view("-scroll") as ScrollView
        val header = view("-header")
        assertEquals(header.bottom, scroll.top)
        val position = IntArray(2)
        header.getLocationInWindow(position)
        val fixed = position[1]
        scroll.scrollTo(0, scroll.getChildAt(0).height)
        header.getLocationInWindow(position)
        assertEquals(fixed, position[1])
        assertTrue(button.height > 0)
        assertTrue(button.top - scroll.scrollY >= 0)
        assertEquals(scroll.height - context.dp(24), button.bottom - scroll.scrollY)
        assertFalse(scroll.canScrollVertically(1))
    }

    @Test fun smartEditingDoneButtonClearsSamsungNavigationBar() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        lateinit var done: TextView
        val dialog = home.createSheet("Smart editing", null, {}) { d ->
            put(home.prose("Keep your wording while adding punctuation."), top = 13)
            put(home.action("Writing styles", true) {}, top = 14)
            done = home.action("Done") { d.dismiss() }
            put(done, top = 10)
        }
        try {
            assertFalse(dialog.isShowing)
            dialog.show()
            for (navigation in listOf(24, 52, 96)) {
                dialog.fit(0, navigation)
                dialog.assertEntireButtonReachable(done)
            }
            dialog.fit(0, 52, 760)
            dialog.assertEntireButtonReachable(done)
            assertTrue(done.performClick())
            assertFalse(dialog.isShowing)
        } finally {
            dialog.dismiss()
            controller.pause().stop().destroy()
        }
    }

    @Test fun keyboardAndNavigationInsetsOverlapWithoutDoublePadding() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        lateinit var save: TextView
        val input = EditText(home)
        val dialog = home.createSheet("API key", {}, {}) {
            put(View(home), h = 480)
            put(input)
            put(home.prose("Stored on this device."), top = 14)
            save = home.action("Verify and save") {}
            put(save, top = 14)
        }
        try {
            dialog.show()
            val attrs = dialog.window!!.attributes
            assertTrue(attrs.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            dialog.fit(0, 72)
            input.requestFocus()
            for (ime in listOf(384, 420, 420, 0)) {
                dialog.fit(ime, 72)
                val scroll = dialog.view("-scroll") as ScrollView
                if (ime > 0) assertTrue(scroll.getChildAt(0).height > scroll.height)
                dialog.assertEntireButtonReachable(save)
            }
        } finally {
            dialog.dismiss()
            controller.pause().stop().destroy()
        }
    }

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun compactFormsLeaveRoomForTheKeyboardAndFixedHeader() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        fun checkForm(action: Int) {
            val dialog = ShadowDialog.getLatestDialog()
            val scroll = dialog.view("-scroll") as ScrollView
            val body = scroll.getChildAt(0) as ViewGroup
            val bottom = body.getChildAt(body.childCount - 1) as TextView
            assertEquals(home.getString(action), bottom.text)
            val header = dialog.view("-header")
            for (keyboard in listOf(0, 330, 375, 0)) {
                dialog.fit(keyboard, 52, 320, 640)
                for (label in listOf(R.string.sheet_back, R.string.sheet_close)) {
                    val target = checkNotNull(header.find(home.getString(label)))
                    assertTrue(target.isClickable && target.isShown)
                    assertTrue(target.width >= home.dp(48) && target.height >= home.dp(48))
                }
                dialog.assertEntireButtonReachable(bottom)
            }
        }
        try {
            home.dialogs.key(Model.OPENAI_FULL)
            checkForm(R.string.verify)
            home.dialogs.key(Model.OR_TURBO)
            val form = ShadowDialog.getLatestDialog().view("-scroll")
            for (selector in listOf(R.string.speech_model_label, R.string.router_route, R.string.writer_default_label)) {
                form.tap(home.getString(selector))
                checkForm(R.string.verify)
            }
            home.dialogs.key(Model.SCRIBE)
            checkForm(R.string.verify)
            home.fileSync.unlock(android.net.Uri.parse("content://example.org/file"), true)
            checkForm(R.string.sync_now)
            home.fileSync.unlock(android.net.Uri.parse("content://example.org/file"), false)
            checkForm(R.string.sync_now)
            home.fileSync.show(SyncStatus(10L, 1, 1, 0, legacy = true))
            checkForm(R.string.sync_disconnect)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun realFormsRemainUsableAboveSystemControls() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val panels = Panels(home)
        fun checkBottom(label: String, ime: Int) {
            val dialog = ShadowDialog.getLatestDialog()
            dialog.fit(ime, 68)
            val scroll = dialog.view("-scroll") as ScrollView
            val body = scroll.getChildAt(0) as ViewGroup
            val bottom = body.getChildAt(body.childCount - 1) as TextView
            assertEquals(label, bottom.text)
            dialog.assertEntireButtonReachable(bottom)
        }
        try {
            panels.editing()
            checkBottom(home.getString(R.string.personal_done), 0)
            for (model in listOf(Model.TURBO, Model.SCRIBE, Model.OPENAI_FULL, Model.GEMINI_LITE)) {
                panels.key(model)
                checkBottom(home.getString(R.string.verify), 410)
                checkBottom(home.getString(R.string.verify), 0)
            }
            for (file in listOf("LICENSE","THIRD_PARTY_NOTICES.md")) {
                assertTrue(home.assets.open(file).bufferedReader().use { it.readText().length > 1000 })
            }
        } finally {
            panels.close()
            controller.pause().stop().destroy()
        }
    }
}
