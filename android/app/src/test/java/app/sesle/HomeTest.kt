package app.sesle

import app.sesle.speech.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w390dp-h850dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTest {
    private fun capture(view: View, name: String, w: Int = 780, h: Int = 1700) {
        val width = View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY)
        val height = View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
        view.measure(width, height)
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/test-screens/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val panel get() = ShadowDialog.getLatestDialog().window!!.decorView
    private fun captureSheet(name: String) {
        val content = panel.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
        val view = content.getChildAt(0)
        val width = view.context.dp(view.resources.configuration.screenWidthDp - 16)
        view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        view.layout(0,0,width,view.measuredHeight)
        val bitmap = Bitmap.createBitmap(width,view.height,Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File("build/test-screens/$name.png")
        file.parentFile?.mkdirs()
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun directCloudflareNeedsTwoFieldsAndDoesNotDependOnTheWorker() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val prefs = home.prefs
        home.window.decorView.tap("Connect Groq")
        panel.tap("Advanced")
        panel.tap("Cloudflare Direct")
        captureSheet("cloudflare-direct")
        assertNotNull(panel.find("Account ID"))
        assertNotNull(panel.find("Workers AI API token"))
        assertNull(panel.find("SESLE_TOKEN"))
        panel.tap("Verify and save")
        assertNotNull(panel.find(home.getString(R.string.need_key, "Cloudflare Direct")))
        panel.tap("Close")
        val local = home.getSharedPreferences("local", 0)
        local.edit().putString("workerSecret", "original").putString("workerV2Model", "CF_TURBO")
            .putString("workerUrl", "https://worker.example.org").putString("model", "CF_DIRECT")
            .putString("cfDirectSecret", "simulated").apply()
        assertTrue(prefs.hasKey)
        assertTrue(prefs.connected(Model.CF_TURBO))
        assertEquals(Provider.CLOUDFLARE, prefs.writer(WritingTask.EDIT).provider)
        home.dialogs.models()
        panel.tap("Smart editing")
        panel.tap("Cloudflare Direct")
        panel.tap("GPT-OSS 120B")
        assertNull(panel.find(home.getString(R.string.writer_worker_update)))
        panel.tap("Use for Smart editing")
        assertEquals(WritingRoute(Provider.CLOUDFLARE, WORKER_LARGE), prefs.writer(WritingTask.EDIT))
        assertEquals(Model.CF_DIRECT.editor, prefs.writer(WritingTask.COMPOSE).id)
        assertFalse(prefs.available(WritingRoute(Provider.WORKER, WORKER_LARGE)))
        val revision = WritingRoute(Provider.CLOUDFLARE, WORKER_LARGE)
        assertEquals(revision, prefs.writer(WritingTask.REVISE))
        assertEquals(revision, prefs.plan.separateWriter(WritingTask.REVISE))
        captureSheet("cloudflare-models")
        prefs.forget(Provider.CLOUDFLARE)
        assertFalse(prefs.hasKey)
        assertTrue(prefs.connected(Model.CF_TURBO))
        assertEquals("original", local.getString("workerSecret", null))
        assertEquals("https://worker.example.org", prefs.workerUrl)
        controller.pause().stop().destroy()
    }

    @Test fun notificationChoicesAreOptInAndAccessibleFromSettings() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        home.selectPage(Page.SETTINGS)
        home.window.decorView.tap("Notifications")
        assertNotNull(panel.find("Weekly summary"))
        assertNotNull(panel.find("One-time Compose tip"))
        assertNotNull(panel.find("Remind me tomorrow"))
        assertTrue(Alert.entries.none { LocalAlerts(home).enabled(it) })
        captureSheet("notifications")
        panel.tap("Done")
        controller.pause().stop().destroy()
    }

    @Test fun setupAndResult() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val view = home.window.decorView
        assertNotNull(view.find("Connect Groq"))
        assertNotNull(view.find("0 / 2"))
        assertNotNull(view.find(home.getString(R.string.key_intro)))
        assertNotNull(view.find(home.getString(R.string.quick_subtitle)))
        capture(view, "setup")
        view.tap("Use another provider")
        assertNotNull(panel.find("OpenRouter"))
        panel.tap("Close")
        view.tap("Try a demo")
        panel.tap("Start demo")
        panel.tap("Stop demo")
        assertNotNull(panel.find("Okay, see you tomorrow."))
        captureSheet("demo")
        panel.tap("Done")
        assertFalse(home.hasMic())
        view.tap("Connect Groq")
        panel.tap("Advanced")
        captureSheet("providers")
        panel.tap("Cloudflare Worker")
        panel.tap("ElevenLabs · Scribe V3 Live")
        panel.tap("Set up connection")
        assertNotNull(panel.find("Verify and save"))
        panel.tap("Close")
        assertEquals(Model.TURBO,home.prefs.model)
        view.tap("Connect Groq")
        assertNull(panel.find("Speech model"))
        assertNotNull(panel.find("Groq API key"))
        assertNotNull(panel.find("Get Groq key ↗"))
        assertNotNull(panel.find(home.getString(R.string.quick_help)))
        assertNotNull(panel.find(home.getString(R.string.key_return)))
        captureSheet("key")
        panel.tap("Get Groq key ↗")
        assertEquals("https://console.groq.com/keys", org.robolectric.Shadows.shadowOf(home).nextStartedActivity.dataString)
        panel.tap("Verify and save")
        assertNotNull(panel.find("Enter your Groq key or access token."))
        panel.tap("Close")
        home.getSharedPreferences("local",0).edit().putString("secret","simulated").apply()
        org.robolectric.Shadows.shadowOf(home.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        home.drawPage()
        assertNotNull(view.find("Auto"))
        assertNotNull(view.find("Smart editing"))
        capture(view,"ready")
        view.tap("Groq · Whisper Turbo")
        panel.tap("Speech recognition")
        panel.tap("Groq")
        panel.tap("Groq · Whisper V3")
        assertEquals(Model.FULL, home.prefs.model)
        home.phaseChanged(Phase.RECORDING)
        home.meter(LIMIT - 8,.8f)
        assertNotNull(view.find("8 seconds left"))
        capture(view,"recording")
        home.phaseChanged(Phase.IDLE)
        val first = "let’s meet tomorrow at four i’ll send the link soon"
        val clean = "Let’s meet tomorrow at four. I’ll send the link soon."
        home.finished(Transcript(clean, original = first))
        assertNotNull(view.find(clean))
        capture(view,"result")
        view.tap("Original")
        assertNotNull(view.find(first))
        view.tap("Copy")
        assertNotNull(view.find("Copied"))
        assertEquals(first,home.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text)
        view.tap("Delete text")
        panel.tap("Cancel")
        assertNotNull(view.find(first))
        view.tap("Delete text")
        panel.tap("Delete text")
        assertNull(view.find(first))
        controller.pause().stop().destroy()
    }

    @Test fun styleAndBubbleSettings() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val view = home.window.decorView
        home.openTab("settings")
        capture(view, "settings")
        view.tap("Writing styles")
        panel.tap("Personal")
        assertNull(panel.find("Enthusiastic"))
        captureSheet("personal")
        panel.tap("Very casual")
        assertEquals(Style.VERY_CASUAL,home.prefs.styleFor("com.whatsapp"))
        assertEquals(Style.FORMAL,home.prefs.styleFor("com.android.chrome"))
        panel.tap("Work")
        assertNull(panel.find("Very casual"))
        panel.tap("Enthusiastic")
        assertEquals(Style.EXCITED,home.prefs.styleFor("com.Slack"))
        panel.tap("Email")
        panel.tap("Casual")
        assertEquals(Style.CASUAL,home.prefs.styleFor("com.google.android.gm"))
        captureSheet("styles")
        panel.tap("Back")
        view.tap("Dictation bubble")
        panel.tap("Bubble appearance")
        panel.tap("Small")
        panel.tap("Shrink to a dot")
        panel.tap("Close")
        assertFalse(home.prefs.shrinkToDot)
        assertEquals(2,home.prefs.bubbleSize)
        home.openTab("settings")
        view.tap("Dictation bubble")
        panel.tap("Bubble appearance")
        panel.tap("Shrink when idle")
        assertEquals(View.GONE,(panel.find("Shrink to a dot")!!.parent as View).visibility)
        panel.tap("Shrink when idle")
        panel.tap("Extra large")
        panel.tap("Shrink to a dot")
        (panel.find("Bubble opacity") as android.widget.SeekBar).progress = 75
        captureSheet("appearance")
        panel.tap("Save")
        assertEquals(3,home.prefs.bubbleSize)
        assertTrue(home.prefs.shrinkToDot)
        assertEquals(75,home.prefs.opacity)
        controller.pause().stop().destroy()
    }

    @Config(qualifiers = "w320dp-h640dp-xhdpi")
    @Test fun narrowSettingsAndReadyState() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val view = home.window.decorView
        capture(view,"narrow",640,1280)
        home.openTab("settings")
        view.tap("Dictation bubble")
        panel.tap("Bubble appearance")
        captureSheet("small-appearance")
        panel.tap("Close")
        home.openTab("dictate")
        home.getSharedPreferences("local",0).edit().putString("secret","simulated").apply()
        org.robolectric.Shadows.shadowOf(home.application).grantPermissions(android.Manifest.permission.RECORD_AUDIO)
        home.drawPage()
        capture(view,"small-ready",640,1280)
        assertNotNull(view.find("Auto"))
        assertNotNull(view.find("Smart"))
        controller.pause().stop().destroy()
    }

    @Test fun rotationKeepsTranscriptOnlyWithinThisActivity() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val first = controller.get()
        first.finished(Transcript("A temporary transcript."))
        controller.recreate()
        assertNotNull(controller.get().window.decorView.find("A temporary transcript."))
        controller.pause().stop().destroy()
        val other = Robolectric.buildActivity(MainActivity::class.java).setup()
        assertNull(other.get().window.decorView.find("A temporary transcript."))
        other.pause().stop().destroy()
    }

    @Config(qualifiers = "tr-w320dp-h640dp-xhdpi")
    @Test fun openRouterShowsTheRoutingChoicesOnCompactScreens() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        try {
            home.dialogs.key(Model.OR_TURBO)
            panel.tap(home.getString(R.string.router_route))
            assertTrue(panel.find(home.getString(R.string.router_cost))!!.isShown)
            captureSheet("openrouter-compact-tr")
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun openRouterSurfacesEditorAndRoutingWithoutChangingTheProvider() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        home.window.decorView.tap("Connect Groq")
        panel.tap("Advanced")
        panel.tap("OpenRouter")
        assertNotNull(panel.find(Model.OR_TURBO.title))
        assertNotNull(panel.find("GPT-OSS 20B + 120B"))
        captureSheet("openrouter")
        panel.tap("Speech model")
        captureSheet("openrouter-model")
        panel.tap("Speech provider preference")
        assertNotNull(panel.find("Prefer speed"))
        captureSheet("openrouter-routing")
        panel.tap("Prefer speed")
        panel.tap("Writing defaults")
        captureSheet("openrouter-writing")
        panel.tap("GPT-6 Luna")
        panel.tap("Close")
        assertFalse(home.prefs.hasKey)
        controller.pause().stop().destroy()
    }

    @Test fun providerMigrationNeverReassignsAnOldCredentialToGroq() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val prefs = home.prefs
        val local = home.getSharedPreferences("local", 0)
        local.edit().putString("model", "OPENAI_MINI").putString("openaiSecret", "old")
            .putString("secret", "other").apply()
        assertEquals(Model.OPENAI_FULL, prefs.model)
        assertTrue(prefs.hasKey)
        assertEquals("gpt-6-luna", prefs.model.editor)
        for (legacy in listOf("EDGE_FULL", "EDGE_TURBO", "CF_TURBO")) {
            local.edit().putString("model", legacy).putString("workerSecret", "old")
                .putString("workerUrl", "https://worker.example.org").apply()
            assertEquals(Model.CF_TURBO, prefs.model)
            assertFalse(prefs.hasKey)
        }
        local.edit().putString("workerV2Model", "CF_TURBO").apply()
        assertTrue(prefs.hasKey)
        assertFalse(prefs.connected(Model.LIVE))
        assertEquals("Cloudflare Workers AI", prefs.model.editProvider)
        assertFalse(prefs.model.notice(home, true).contains("Groq"))
        prefs.forget(Provider.WORKER)
        assertFalse(local.contains("workerV2Model"))
        assertTrue(prefs.connected(Provider.GROQ))
        controller.pause().stop().destroy()
    }

    @Test fun openRouterCredentialAndWritingContextAreIndependent() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val prefs = home.prefs
        val local = home.getSharedPreferences("local", 0)
        local.edit().putString("openaiSecret", "first").putString("routerSecret", "second").apply()
        prefs.model = Model.OR_TURBO
        assertTrue(prefs.hasKey)
        assertFalse(Provider.OPENROUTER.associatedData(null).contentEquals(Provider.OPENAI.associatedData(null)))
        assertFalse(prefs.canReuse(Provider.OPENROUTER, "https://worker.example.org"))
        assertTrue(prefs.canReuse(Provider.OPENROUTER, null))
        val start = prefs.writingRoute
        local.edit().putString("routerRoute", "CHEAPEST").apply()
        assertNotEquals(start, prefs.writingRoute)
        val cost = prefs.writingRoute
        local.edit().putString("routerEditor", "openai/gpt-6-luna").apply()
        assertNotEquals(cost, prefs.writingRoute)
        assertEquals("openai/gpt-6-luna", prefs.routerOptions.editor)
        prefs.forget(Provider.OPENROUTER)
        assertFalse(prefs.hasKey)
        assertTrue(prefs.connected(Provider.OPENAI))
        assertEquals(RouterOptions(), prefs.routerOptions)
        controller.pause().stop().destroy()
    }

    @Test fun modelsAndCredentialsAreIndependent() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val view = home.window.decorView
        val prefs = home.prefs
        val local = home.getSharedPreferences("local",0)
        local.edit().putString("secret","saved").apply()
        home.drawPage()
        for (model in listOf(Model.GEMINI_LITE, Model.GEMINI_FLASH, Model.OPENAI_FULL)) {
            home.openTab("settings")
            view.tap(home.getString(R.string.provider_model))
            panel.tap("Speech recognition")
            panel.tap(model.provider.title)
            captureSheet(model.provider.name.lowercase())
            panel.tap(model.title)
            assertNotNull(panel.find("Verify and save"))
            panel.tap("Verify and save")
            assertEquals(Model.TURBO,prefs.model)
            panel.tap("Close")
        }
        local.edit().putString("geminiSecret","mock").putString("openaiSecret","mock2").apply()
        for (model in listOf(Model.GEMINI_FLASH, Model.OPENAI_FULL, Model.TURBO)) {
            home.openTab("settings")
            view.tap(home.getString(R.string.provider_model))
            panel.tap("Speech recognition")
            panel.tap(model.provider.title)
            panel.tap(model.title)
            assertEquals(model,prefs.model)
            panel.tap("Close")
        }
        prefs.forget(Provider.OPENAI)
        assertFalse(prefs.connected(Provider.OPENAI))
        assertTrue(prefs.connected(Provider.GEMINI))
        assertTrue(prefs.connected(Provider.GROQ))
        assertFalse(prefs.connected(Provider.WORKER))
        assertFalse(Provider.OPENAI.associatedData(null).contentEquals(Provider.GEMINI.associatedData(null)))
        assertThrows(IllegalArgumentException::class.java) { Provider.GROQ.associatedData("https://example.org") }
        controller.pause().stop().destroy()
    }

    @Test fun interfaceLanguageIsIndependentAndSpokenPreferenceMigrates() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val view = home.window.decorView
        val local = home.getSharedPreferences("local",0)
        assertEquals(SpokenLanguage.AUTO,home.prefs.spokenLanguage)
        local.edit().putBoolean("auto",false).apply()
        assertEquals(SpokenLanguage.TURKISH,home.prefs.spokenLanguage)
        home.openTab("settings")
        view.tap("Spoken language")
        captureSheet("spoken")
        panel.tap("English")
        assertEquals(SpokenLanguage.ENGLISH,home.prefs.spokenLanguage)
        view.tap("Smart editing")
        captureSheet("editing")
        panel.tap("Done")
        view.tap("App language")
        captureSheet("languages")
        val nativeNames = listOf("en", "tr", "es", "de", "fr", "pt").associateWith { tag ->
            val locale = Locale.forLanguageTag(tag)
            locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
        }
        for (name in nativeNames.values) assertNotNull(panel.find(name))
        panel.tap(nativeNames.getValue("tr"))
        assertEquals("tr",home.getSystemService(android.app.LocaleManager::class.java).applicationLocales[0].language)
        assertEquals(SpokenLanguage.ENGLISH,home.prefs.spokenLanguage)
        controller.pause().stop().destroy()
    }

    @Test fun localToolsAndSyncFlow() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val book = Lexicon(listOf(Phrase("Grok", "Groq", false),
            Phrase("my signature", "Alex Morgan\nProduct team", true)))
        home.phrases.show(book, false)
        captureSheet("dictionary")
        panel.tap("Grok")
        captureSheet("word")
        panel.tap("Back")
        panel.tap("Test locally")
        (panel.find("Spoken phrase") as android.widget.EditText).setText("hello Grok")
        assertNotNull(panel.find("hello Groq"))
        home.phrases.show(book, true)
        captureSheet("snippets")
        panel.tap("Add snippet")
        panel.tap("Save")
        assertNotNull(panel.find(home.getString(R.string.lex_invalid)))
        home.fileSync.show(null)
        captureSheet("sync")
        home.fileSync.unlock(android.net.Uri.parse("content://example.org/doc"), true)
        panel.tap("Sync now")
        val password = panel.find("Sync password") as android.widget.EditText
        assertNotNull(password.error)
        assertFalse(password.isSaveEnabled)
        home.bubbleOptions()
        captureSheet("controls")
        controller.pause().stop().destroy()
    }

    @Config(qualifiers = "tr-w320dp-h640dp-xhdpi")
    @Test fun automaticGroqModelsFitOnACompactScreen() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        try {
            home.getSharedPreferences("local", 0).edit().putString("secret", "fixture").apply()
            home.dialogs.models()
            captureSheet("models-compact-tr")
            panel.tap(home.getString(R.string.compose_revise))
            assertNotNull(panel.find("Groq · GPT-OSS 120B"))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun existingOpenRouterAccountHasSeparateModelAndKeyForms() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        try {
            val local = home.getSharedPreferences("local", 0)
            local.edit().putString("routerSecret", "fixture").putString("model", "OR_FULL")
                .putString("routerRoute", "FASTEST").apply()
            val start = home.prefs.plan
            home.dialogs.models()
            assertNotNull(panel.find("OpenRouter · GPT-OSS 120B"))
            assertNotNull(panel.find("Speech provider preference · Prefer speed"))
            panel.tap("API keys")
            panel.tap("OpenRouter")
            assertNotNull(panel.find("OpenRouter API key"))
            assertNull(panel.find("Speech model"))
            assertNull(panel.find("Speech provider preference"))
            assertNull(panel.find("Writing defaults"))
            panel.tap("Back")
            panel.tap("Back")
            panel.tap("Speech recognition")
            panel.tap("OpenRouter")
            assertNull(panel.find("OpenRouter API key"))
            assertNull(panel.find("Get OpenRouter key ↗"))
            assertNotNull(panel.find("Prefer speed"))
            assertNotNull(panel.find(Model.OR_FULL.title))
            assertNotNull(panel.find("Writing defaults"))
            panel.tap("Prefer speed")
            captureSheet("openrouter-saved")
            panel.tap("Auto")
            panel.tap("Writing defaults")
            panel.tap("GPT-6 Luna")
            assertTrue(panel.find("GPT-6 Luna")!!.isShown)
            panel.tap("Back")
            assertEquals(start, home.prefs.plan)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test fun advancedSelectionShowsTheActualModelAndMonthlyCostBeforeSaving() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val local = home.getSharedPreferences("local", 0)
        val prefs = home.prefs
        local.edit().putString("workerSecret", "fixture").putString("workerV2Model", "CF_TURBO")
            .putString("workerUrl", "https://worker.example.org").putString("model", "CF_TURBO")
            .putStringSet("workerEditors", setOf(Model.CF_TURBO.editor, WORKER_LARGE))
            .putString("anthropicSecret", "fixture").apply()
        home.openTab("settings")
        home.window.decorView.tap("Models & cost")
        assertNotNull(panel.find("Workers AI · Whisper Turbo"))
        assertNotNull(panel.find("Cloudflare Worker · GPT-OSS 20B"))
        assertNotNull(panel.find(home.price(prefs.plan.cost(true))))
        captureSheet("models-cloudflare")
        panel.tap("Estimated monthly cost")
        assertTrue(panel.find(home.getString(R.string.cost_profile))!!.isShown)
        captureSheet("cost-details")
        panel.tap("Estimated monthly cost")
        panel.tap("Compose")
        captureSheet("compose-providers")
        panel.tap("Cloudflare Worker")
        panel.tap("GPT-OSS 120B")
        assertNotNull(panel.find(WORKER_LARGE))
        assertTrue(prefs.plan.pinned.isEmpty())
        captureSheet("choose-worker-120")
        panel.tap("Use for Compose")
        assertEquals(WORKER_LARGE, prefs.writer(WritingTask.COMPOSE).id)
        assertEquals(WORKER_LARGE, prefs.writer(WritingTask.REVISE).id)
        panel.tap("Revise")
        panel.tap("Claude")
        panel.tap("Claude Haiku 5.5")
        panel.tap("Use for Revise")
        assertEquals(Model.CF_TURBO, prefs.model)
        assertEquals(Provider.ANTHROPIC, prefs.writer(WritingTask.REVISE).provider)
        assertTrue(home.composeNotice(prefs).contains("Anthropic"))
        assertNotNull(panel.find("Anthropic · Claude Haiku 5.5"))
        captureSheet("models-mixed")
        panel.tap("Reset writing models")
        panel.tap("Cancel")
        assertEquals(2, prefs.plan.pinned.size)
        panel.tap("Reset writing models")
        panel.tap("Use automatic selection")
        assertTrue(prefs.plan.pinned.isEmpty())
        assertTrue(prefs.connected(Provider.ANTHROPIC))
        assertEquals(WORKER_LARGE, prefs.plan.separateWriter(WritingTask.REVISE)?.id)
        assertEquals(Model.CF_TURBO, prefs.model)
        controller.pause().stop().destroy()
    }

    @Test fun legacyWorkersKeepTheirEditorAndNeverClaimSupportFor120B() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val prefs = home.prefs
        home.getSharedPreferences("local", 0).edit().putString("workerSecret", "fixture")
            .putString("workerV2Model", "CF_TURBO").putString("workerUrl", "https://worker.example.org")
            .putString("model", "CF_TURBO").apply()
        home.dialogs.models()
        panel.tap("Compose")
        panel.tap("Cloudflare Worker")
        panel.tap("GPT-OSS 120B")
        assertNotNull(panel.find(home.getString(R.string.writer_worker_update)))
        assertNull(panel.find("Use for Compose"))
        panel.tap("Set up connection")
        assertNotNull(panel.find("Verify and save"))
        panel.tap("Back")
        assertNotNull(panel.find(WORKER_LARGE))
        assertTrue(prefs.plan.pinned.isEmpty())
        assertTrue(prefs.hasKey)
        assertFalse(prefs.available(WritingRoute(Provider.WORKER, WORKER_LARGE)))
        assertEquals(Model.CF_TURBO.editor, prefs.writer(WritingTask.REVISE).id)
        assertNull(prefs.plan.separateWriter(WritingTask.REVISE))
        controller.pause().stop().destroy()
    }

    @Test fun textOnlyKeySetupKeepsTheSpeechServiceAndDoesNotSendAnUnverifiedDraft() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val home = controller.get()
        val prefs = home.prefs
        val local = home.getSharedPreferences("local", 0)
        local.edit().putString("secret", "fixture").apply()
        home.dialogs.models()
        panel.tap("Compose")
        panel.tap("Claude")
        panel.tap("Claude Sonnet 5.6")
        panel.tap("Set up connection")
        assertNotNull(panel.find("Claude API key"))
        assertNotNull(panel.find("Compose · Claude Sonnet 5.6"))
        panel.tap("Verify and save")
        assertTrue(panel.find(home.getString(R.string.need_key, "Claude"))!!.isShown)
        panel.tap("Close")
        assertTrue(prefs.plan.pinned.isEmpty())
        assertEquals(Model.TURBO, prefs.model)
        assertFalse(prefs.connected(Provider.ANTHROPIC))
        local.edit().putString("routerSecret", "fixture").apply()
        val custom = WritingRoute(Provider.OPENROUTER, "example/unknown:free")
        prefs.setWriter(WritingTask.EDIT, custom)
        val plan = prefs.writingRoute
        assertTrue(plan.plan.cost(true).unknown)
        assertFalse(plan.plan.cost(false).unknown)
        home.dialogs.connections()
        panel.tap("OpenRouter")
        assertNotNull(panel.find("Writing only · example/unknown:free"))
        assertNull(panel.find("Speech provider preference"))
        panel.tap("Close")
        prefs.model = Model.FULL
        assertEquals(custom, prefs.writer(WritingTask.EDIT))
        prefs.forget(Provider.OPENROUTER)
        assertEquals(custom, prefs.writer(WritingTask.EDIT))
        assertFalse(prefs.available(custom))
        assertNotEquals(plan, prefs.writingRoute)
        prefs.model = Model.TURBO
        prefs.forget(Provider.GROQ)
        assertFalse(prefs.quickStart)
        prefs.setWriter(WritingTask.EDIT, null)
        assertTrue(prefs.quickStart)
        assertEquals(Provider.GROQ, prefs.writer(WritingTask.EDIT).provider)
        controller.pause().stop().destroy()
    }
}
