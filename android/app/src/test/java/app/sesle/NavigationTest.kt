package app.sesle

import android.Manifest
import android.content.Intent
import android.graphics.Insets
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import app.sesle.speech.Model
import app.sesle.speech.Provider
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
import org.robolectric.shadows.ShadowDialog

internal fun View.find(label: String): View? {
    if ((this as? TextView)?.text?.toString() == label || contentDescription == label) return this
    if (this is ViewGroup) for (i in 0 until childCount) getChildAt(i).find(label)?.let { return it }
    return null
}

private fun View.button(label: String): View {
    var target = checkNotNull(find(label)) { "Missing action: $label" }
    while (!target.isClickable) target = target.parent as View
    assertTrue("Action unavailable: $label", target.isEnabled && target.isShown)
    return target
}

internal fun View.tap(label: String) {
    val target = button(label)
    if (target is Switch) {
        val before = target.isChecked
        target.performClick()
        assertNotEquals(before, target.isChecked)
    } else assertTrue(label, target.performClick())
}

private val tabs = mapOf("dictate" to R.string.nav_dictate, "library" to R.string.nav_library,
    "settings" to R.string.nav_settings)

private fun MainActivity.tab(name: String): View =
    checkNotNull(window.decorView.findViewWithTag<View>("sesle-tab-$name")) { "Missing tab: $name" }

private fun MainActivity.assertPage(name: String) {
    for ((key, label) in tabs) {
        val tab = tab(key)
        assertTrue("Tab unavailable: $key", tab.isShown && tab.isEnabled)
        assertEquals("Tab selection: $key", name == key, tab.isSelected)
        assertNotNull("Missing localized tab label: $key", tab.find(getString(label)))
    }
    assertTrue(window.decorView.findViewWithTag<View>("sesle-page-$name")?.isShown == true)
    assertFalse("Tab pages must not be dialogs", ShadowDialog.getLatestDialog()?.isShowing == true)
}

internal fun MainActivity.openTab(name: String) {
    val target = tab(name)
    assertTrue("Tab unavailable: $name", target.isShown && target.isEnabled)
    if (!target.isSelected) assertTrue(target.performClick())
    assertPage(name)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NavigationTest {
    private fun activity(ready: Boolean = false, test: MainActivity.() -> Unit) {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        try {
            if (ready) {
                home.getSharedPreferences("local", 0).edit().putString("secret", "simulated").apply()
                shadowOf(home.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
                home.drawPage()
            }
            home.test()
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private val dialog get() = ShadowDialog.getLatestDialog().also { assertTrue(it.isShowing) }
    private val panel get() = dialog.window!!.decorView
    private fun checkSheet(title: String) {
        val header = panel.findViewWithTag<View>("sesle-sheet-header")
        assertTrue("Expected sheet: $title", header.find(title)?.isShown == true)
        header.button("Back")
        header.button("Close")
    }

    @Suppress("DEPRECATION")
    private fun systemBack() {
        dialog.onBackPressed()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun outsideTap() {
        assertTrue(panel.findViewWithTag<View>("sesle-sheet-root").performClick())
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun tabsAreAvailableBeforeSetupAndBackReturnsToDictate() = activity {
        assertPage("dictate")
        window.decorView.tap(getString(R.string.app_language) + ", " + appLanguageName())
        checkSheet("App language")
        systemBack()
        assertPage("dictate")
        openTab("library")
        openTab("settings")
        val page = window.decorView.findViewWithTag<View>("sesle-page-settings")
        for (id in listOf(R.string.personal_styles, R.string.home_smart_edit, R.string.spoken,
            R.string.app_language, R.string.home_bubble, R.string.provider_model, R.string.home_api_keys,
            R.string.lex_dictionary, R.string.lex_snippets, R.string.transfer, R.string.sync_title, R.string.privacy_help,
            R.string.licenses, R.string.home_microphone)) page.button(getString(id))
        navigateBack()
        assertPage("dictate")
        openTab("library")
        navigateBack()
        assertPage("dictate")
        assertFalse(isFinishing)
        assertFalse(prefs.hasKey)
        assertFalse(hasMic())
    }

    @Test fun writingStylesRememberTheirCallerAndCloseAlwaysReturnsToTheTab() = activity {
        openTab("settings")
        window.decorView.tap("Writing styles")
        checkSheet("Writing styles")
        panel.tap("Back")
        assertPage("settings")
        window.decorView.tap("Smart editing")
        panel.tap("Writing styles")
        panel.tap("Personal")
        checkSheet("Personal")
        systemBack()
        checkSheet("Writing styles")
        outsideTap()
        checkSheet("Smart editing")
        panel.tap("Writing styles")
        panel.tap("Back")
        checkSheet("Smart editing")
        panel.tap("Writing styles")
        panel.tap("Personal")
        panel.tap("Close")
        assertPage("settings")
    }

    @Test fun providerSetupProtectsInputAndBackDistinguishesSetupFromKeyManagement() = activity {
        window.decorView.tap("Connect Groq")
        panel.tap("Advanced")
        for (provider in listOf(Provider.GROQ, Provider.OPENAI, Provider.GEMINI, Provider.OPENROUTER)) {
            panel.tap(provider.title)
            val title = getString(R.string.key_label, provider.title)
            checkSheet(title)
            panel.button(getString(R.string.get_key, provider.title))
            if (provider == Provider.OPENAI) {
                assertNull(panel.find("Speech model"))
                assertTrue(panel.find("Editor · GPT-6 Luna")!!.isShown)
            } else panel.button("Speech model")
            val input = panel.findViewWithTag<View>("sesle-sheet-scroll").findInput()
            assertEquals(getString(R.string.show_key_hint), input.hint)
            assertFalse(input.isSaveEnabled)
            assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO, input.importantForAutofill)
            assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, input.inputType and InputType.TYPE_MASK_VARIATION)
            assertTrue(input.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0)
            input.setText("temporary value")
            if (provider == Provider.GROQ) {
                panel.tap("Speech model")
                panel.tap(Model.FULL.title)
                assertEquals("temporary value", panel.findInput().text.toString())
                assertEquals(Model.TURBO, prefs.model)
            }
            systemBack()
            assertTrue(input.text.isEmpty())
            checkSheet("Choose provider")
            assertFalse(prefs.connected(provider))
        }
        panel.tap("Back")
        checkSheet("Connect Groq")
        systemBack()
        assertPage("dictate")
        openTab("settings")
        window.decorView.tap("API keys")
        panel.tap("OpenAI")
        checkSheet("OpenAI API key")
        panel.tap("Back")
        checkSheet("API keys")
        systemBack()
        assertPage("settings")
    }

    @Test fun dictateAndSettingsShareOnePlanAndOnlyTheSelectedTaskIsPinned() = activity(ready = true) {
        window.decorView.tap("Models & cost")
        checkSheet("Models & cost")
        assertNotNull(panel.find("Groq · GPT-OSS 120B"))
        panel.tap("Revise")
        panel.tap("Groq")
        panel.tap("GPT-OSS 20B")
        panel.tap("Use for Revise")
        assertEquals(setOf(WritingTask.REVISE), prefs.plan.pinned.keys)
        assertNotNull(panel.find("Fixed"))
        assertNull(panel.find("Groq · GPT-OSS 120B"))
        panel.tap("Close")
        openTab("settings")
        window.decorView.tap("Models & cost")
        assertNotNull(panel.find("Fixed"))
        panel.tap("Speech recognition")
        panel.tap("Groq")
        panel.tap(Model.FULL.title)
        assertEquals(Model.FULL, prefs.model)
        assertEquals(Model.TURBO.editor, prefs.writer(WritingTask.REVISE).id)
        panel.tap("Revise")
        panel.tap("Use automatic selection")
        assertNotNull(panel.find("Groq · GPT-OSS 120B"))
        panel.tap("Use for Revise")
        assertTrue(prefs.plan.pinned.isEmpty())
        assertEquals(OSS_LARGE, prefs.plan.separateWriter(WritingTask.REVISE)?.id)
        panel.tap("Close")
        openTab("dictate")
        assertNotNull(window.decorView.find(Model.FULL.title))
        window.decorView.tap("Models & cost")
        assertNotNull(panel.find("Groq · GPT-OSS 120B"))
    }

    @Test fun openRouterShowsOneListAndBackPreservesTheUnsavedKey() = activity {
        dialogs.key(Model.OR_TURBO)
        val key = panel.findInput("OpenRouter API key")
        key.setText("temporary value")
        val routing = panel.button("Speech provider preference")
        assertEquals(getString(R.string.choice_collapsed), routing.stateDescription)
        panel.tap("Auto")
        assertEquals(getString(R.string.choice_expanded), routing.stateDescription)
        assertTrue(panel.button("Auto").isSelected)
        assertFalse(panel.button("Prefer lower cost").isSelected)

        panel.tap("Writing defaults")
        assertNull(panel.find("Prefer lower cost"))
        assertNotNull(panel.find("GPT-6 Luna"))
        systemBack()
        checkSheet("OpenRouter API key")
        assertNull(panel.find("GPT-6 Luna"))

        panel.tap(Model.OR_TURBO.title)
        assertNotNull(panel.find(Model.OR_FULL.title))
        panel.tap("Speech model")
        assertNull(panel.find(Model.OR_FULL.title))
        panel.tap("Auto")
        panel.tap("Back")
        assertNull(panel.find("Prefer speed"))
        panel.tap("Auto")
        outsideTap()
        checkSheet("OpenRouter API key")
        assertEquals(getString(R.string.choice_collapsed), routing.stateDescription)
        assertSame(key, panel.findInput("OpenRouter API key"))
        assertEquals("temporary value", key.text.toString())

        panel.tap("Auto")
        panel.tap("Prefer speed")
        assertNull(panel.find("Auto"))
        panel.tap("Prefer speed")
        assertTrue(panel.button("Prefer speed").isSelected)
        assertFalse(panel.button("Auto").isSelected)
        panel.tap("Prefer speed")
        assertEquals(getString(R.string.choice_collapsed), routing.stateDescription)
        assertEquals(RouterOptions(), prefs.routerOptions)
    }

    @Test fun openRouterOptionsAreLocalUntilTheConnectionIsVerified() = activity {
        window.decorView.tap("Connect Groq")
        panel.tap("Advanced")
        panel.tap("OpenRouter")
        checkSheet("OpenRouter API key")
        panel.button("Get OpenRouter key ↗")
        val credential = panel.findInput("OpenRouter API key")
        credential.setText("temporary value")
        panel.tap("Speech model")
        panel.tap(Model.OR_FULL.title)
        panel.tap("Speech provider preference")
        panel.tap("Prefer lower cost")
        panel.tap("Writing defaults")
        panel.tap("GPT-6 Luna")
        assertEquals("temporary value", credential.text.toString())
        assertTrue(panel.find("GPT-6 Luna")!!.isShown)
        assertTrue(panel.find("Prefer lower cost")!!.isShown)
        panel.tap("Writing defaults")
        panel.tap("Custom model ID")
        panel.findInput("Custom model ID").setText("https://example.org")
        panel.tap("Verify and save")
        assertTrue(panel.find(getString(R.string.router_id_error))!!.isShown)
        assertFalse(prefs.hasKey)
        assertEquals(RouterOptions(), prefs.routerOptions)
        systemBack()
        assertTrue(credential.text.isEmpty())
        checkSheet("Choose provider")
    }

    @Test fun workerUpgradeOnlyReusesTokensWithTheOriginalAddress() = activity {
        val original = "https://sesle.example.org"
        val local = getSharedPreferences("local", 0)
        local.edit().putString("workerUrl", original).putString("workerSecret", "simulated")
            .putString("model", "EDGE_FULL").apply()
        assertFalse(prefs.hasKey)
        assertTrue(prefs.canReuse(Provider.WORKER, original))
        assertFalse(prefs.canReuse(Provider.WORKER, "https://other.example.org"))
        drawPage()
        window.decorView.tap("Choose provider")
        panel.tap("Cloudflare Worker")
        assertNull(panel.find(Model.TURBO.title))
        panel.tap(Model.CF_TURBO.title)
        assertTrue(panel.find(getString(R.string.worker_upgrade))!!.isShown)
        panel.tap("Set up connection")
        val address = panel.findInput(getString(R.string.worker_url))
        assertEquals(original, address.text.toString())
        address.setText("https://other.example.org")
        panel.tap("Verify and save")
        assertTrue(panel.find(getString(R.string.need_key, "Cloudflare Worker"))!!.isShown)
        assertEquals(original, prefs.workerUrl)
        systemBack()
        checkSheet(Model.CF_TURBO.title)
    }

    private fun View.findInput(label: String? = null): EditText {
        fun input(view: View): EditText? {
            if (view is EditText && (label == null || view.contentDescription == label)) return view
            if (view is ViewGroup) for (i in 0 until view.childCount) input(view.getChildAt(i))?.let { return it }
            return null
        }
        return checkNotNull(input(this)) { "Missing input field: $label" }
    }

    @Test fun dictionaryAndSnippetDraftsSurviveBackAndDismissUntilDiscardIsExplicit() = activity {
        openTab("settings")
        val book = Lexicon(listOf(Phrase("grok", "Groq", false), Phrase("android", "Android", false),
            Phrase("my signature", "Alex Morgan\nProduct team", true)))
        phrases.show(book, false)
        val search = getString(R.string.lex_search)
        val term = getString(R.string.lex_term)
        panel.findInput(search).setText("gro")
        assertNull(panel.find("Android"))
        panel.tap("Groq")
        panel.findInput(term).setText("Draft spelling")
        panel.tap(getString(R.string.lex_delete))
        panel.tap("Cancel")
        assertEquals("Draft spelling", panel.findInput(term).text.toString())
        systemBack()
        checkSheet(getString(R.string.nav_discard))
        outsideTap()
        assertEquals("Draft spelling", panel.findInput(term).text.toString())
        panel.tap("Back")
        panel.tap(getString(R.string.nav_discard_action))
        checkSheet("Dictionary")
        assertEquals("gro", panel.findInput(search).text.toString())
        assertNull(panel.find("Android"))
        panel.button("Groq")
        panel.tap("Back")
        assertPage("settings")
        phrases.show(book, true)
        assertTrue(panel.findInput(search).text.isEmpty())
        panel.tap("Add snippet")
        val trigger = getString(R.string.lex_trigger)
        val body = getString(R.string.lex_text)
        panel.findInput(trigger).setText("new text")
        panel.findInput(body).setText("First line\nSecond line")
        panel.tap("Close")
        checkSheet(getString(R.string.nav_discard))
        panel.tap(getString(R.string.nav_continue_edit))
        assertEquals("new text", panel.findInput(trigger).text.toString())
        assertEquals("First line\nSecond line", panel.findInput(body).text.toString())
        panel.tap("Close")
        panel.tap(getString(R.string.nav_discard_action))
        assertPage("settings")
    }

    @Test fun bubbleControlsAndHelpDoNotGrantConsent() = activity {
        // Account for the separate first-launch notification prompt before testing Accessibility.
        val launch = shadowOf(this)
        assertEquals("android.content.pm.action.REQUEST_PERMISSIONS", launch.nextStartedActivity?.action)
        assertArrayEquals(arrayOf(Manifest.permission.POST_NOTIFICATIONS), launch.lastRequestedPermission.requestedPermissions)
        openTab("settings")
        window.decorView.tap("Dictation bubble")
        panel.tap("Bubble controls")
        checkSheet("Bubble controls")
        systemBack()
        checkSheet("Dictation bubble")
        panel.tap("Bubble appearance")
        panel.tap("Back")
        checkSheet("Dictation bubble")
        panel.tap("Enable bubble")
        panel.button("Agree and open settings")
        panel.tap("Not now")
        assertFalse(prefs.consent)
        assertNull(shadowOf(this).nextStartedActivity)
        checkSheet("Dictation bubble")
        panel.tap("Close")
        assertPage("settings")
        window.decorView.tap("Help and privacy")
        for (label in listOf("Try a demo", "Dictation bubble", "API keys")) panel.button(label)
        assertTrue(panel.find(getString(R.string.privacy))?.isShown == true)
        panel.tap("Dictation bubble")
        panel.tap("Back")
        checkSheet("Help and privacy")
        panel.tap("Back")
        assertPage("settings")
    }

    @Test fun navigationCannotInterruptAnActiveTake() = activity(ready = true) {
        val screen = window.decorView
        screen.button(getString(R.string.home_start))
        for (phase in listOf(Phase.RECORDING, Phase.TRANSCRIBING, Phase.FORMATTING)) {
            phaseChanged(phase)
            if (phase == Phase.RECORDING) screen.button(getString(R.string.home_stop))
            screen.button(getString(R.string.home_cancel))
            for (name in tabs.keys) {
                val target = screen.findViewWithTag<View>("sesle-tab-$name")
                assertTrue("$name active during $phase", target == null || !target.isShown || !target.isEnabled)
            }
        }
        phaseChanged(Phase.IDLE)
        assertPage("dictate")
        screen.button(getString(R.string.home_start))
    }

    private fun View.position(): IntArray = IntArray(2).also { getLocationInWindow(it) }

    private fun View.assertReachableByScrolling() {
        val viewport = generateSequence(parent as? View) { it.parent as? View }
            .filterIsInstance<ScrollView>().first()
        val top = viewport.position()[1]
        val bottom = top + viewport.height
        viewport.scrollBy(0, maxOf(0, position()[1] + height - bottom))
        val y = position()[1]
        assertTrue("Action clipped or covered by the recorder", y >= top && y + height <= bottom)
    }

    private fun MainActivity.fitScreen() {
        val content = window.decorView.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val insets = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, dp(36), 0, 0))
            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, dp(52)))
            .build()
        content.dispatchApplyWindowInsets(insets)
        content.measure(View.MeasureSpec.makeMeasureSpec(dp(320), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dp(640), View.MeasureSpec.EXACTLY))
        content.layout(0, 0, dp(320), dp(640))
        val origin = content.position()
        var right = origin[0]
        for (name in tabs.keys) {
            val tab = tab(name)
            val (x, y) = tab.position()
            assertTrue(name, tab.width >= dp(48) && tab.height >= dp(48))
            assertTrue("Tab overlaps another or the edge: $name", x >= right && x + tab.width <= origin[0] + dp(320))
            assertTrue("Tab overlaps system bars: $name", y >= origin[1] + dp(36) && y + tab.height <= origin[1] + dp(588))
            right = x + tab.width
        }
    }

    @Test fun longDictationKeepsActionsAboveTextAndSharesTheSelectedVersionAfterBack() = activity(ready = true) {
        val raw = "we will meet at four ".repeat(120).trim()
        val edited = "We will meet at four. ".repeat(120).trim()
        finished(Transcript(edited, original = raw))
        val screen = window.decorView
        fitScreen()
        val text = screen.find(edited) as TextView
        assertFalse(text.isSaveEnabled)
        assertTrue(text.height > dp(640))
        for (id in listOf(R.string.home_copy, R.string.journal_save_as_note, R.string.home_share)) {
            val action = screen.button(getString(id))
            assertTrue("Action below long transcript", action.position()[1] + action.height <= text.position()[1])
            action.assertReachableByScrolling()
        }
        screen.tap("Original")
        for (name in listOf("settings", "library")) {
            openTab(name)
            navigateBack()
            assertPage("dictate")
            assertTrue(screen.find(raw)?.isShown == true)
        }
        screen.tap(getString(R.string.home_share))
        val chooser = shadowOf(this).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("text/plain", send.type)
        assertEquals(raw, send.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test fun localizedTabsAndSetupRemainUsableOnCompactScreensWithLargerType() {
        val initial = RuntimeEnvironment.getQualifiers()
        val scale = RuntimeEnvironment.getFontScale()
        val translations = mutableSetOf<List<String>>()
        try {
            for (language in listOf("en", "de", "fr", "es", "pt", "tr")) {
                RuntimeEnvironment.setQualifiers("$language-w320dp-h640dp-xhdpi")
                RuntimeEnvironment.setFontScale(1.3f)
                activity {
                    assertEquals(language, resources.configuration.locales[0].language)
                    assertTrue("Fallback navigation for $language", translations.add(tabs.values.map { getString(it) }))
                    assertPage("dictate")
                    fitScreen()
                    for (id in listOf(R.string.quick_start, R.string.home_demo, R.string.home_microphone)) {
                        window.decorView.button(getString(id))
                    }
                    openTab("settings")
                    fitScreen()
                    window.decorView.tap(getString(R.string.home_smart_edit))
                    panel.button(getString(R.string.personal_styles))
                    panel.tap(getString(R.string.personal_done))
                    assertPage("settings")
                }
            }
        } finally {
            RuntimeEnvironment.setQualifiers(initial)
            RuntimeEnvironment.setFontScale(scale)
        }
    }
}
