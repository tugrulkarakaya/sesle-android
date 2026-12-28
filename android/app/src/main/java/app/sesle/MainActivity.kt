package app.sesle

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.*
import android.widget.*
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import app.sesle.speech.*

/** Retain only in memory across rotations. No saved-state bundle, audio file or transcript log. */
private class Take(context: Context) : Listener {
    private val app = context.applicationContext
    val engine = Dictation(app, this)
    var screen: MainActivity? = null
    var elapsed: Pair<Model, Long>? = null
    var result: Transcript? = null
    var original = false
    var problem: String? = null
    var second = -1
    var selected = Page.DICTATE
    val offsets = IntArray(Page.entries.size)
    var showingNotes = false
    var draft: NoteDraft? = null
    var compose = false
    var writing: WritingDraft? = null
    var revising = false

    // A result can arrive while the activity is between instances during rotation.
    fun accept(pair: DraftPair) {
        writing = WritingDraft(app, pair, writing.takeIf { revising })
        revising = false
        compose = true
        problem = null
        offsets[Page.DICTATE.ordinal] = 0
    }

    override fun composed(result: DraftPair) {
        screen?.composed(result) ?: accept(result)
    }
    override fun phaseChanged(phase: Phase) {
        if (phase == Phase.RECORDING) second = -1
        screen?.phaseChanged(phase)
    }
    override fun meter(seconds: Int, amplitude: Float) {
        second = seconds
        screen?.meter(seconds, amplitude)
    }
    override fun elapsed(model: Model, ms: Long) {
        elapsed = model to ms
    }
    override fun finished(result: Transcript) {
        this.result = result
        original = false
        screen?.finished(result)
    }
    override fun failed(reason: String) {
        revising = false
        problem = reason
        screen?.failed(reason)
    }
}

class MainActivity : Activity(), Listener {
    internal val prefs by lazy { Preferences(this) }
    private val take by lazy { lastNonConfigurationInstance as? Take ?: Take(this) }
    private val engine get() = take.engine
    internal val dialogs by lazy { Panels(this) }
    internal val phrases by lazy { PhrasePanel(this) }
    internal val transfer by lazy { SharePanel(this) }
    internal val fileSync by lazy { SyncPanel(this) }

    @Deprecated("Document picker callback for framework Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SCAN_COPY) transfer.scanned(data?.getStringExtra("code"))
        if (requestCode == IMPORT_COPY && resultCode == RESULT_OK) {
            data?.data?.takeIf { it.scheme == "content" }?.let(transfer::receive)
            return
        }
        phrases.onFile(requestCode, resultCode, data?.data)
        fileSync.onFile(requestCode, resultCode, data?.data)
    }
    internal val bubbleReady get() = prefs.consent && DictationService.connected
    private val ready get() = prefs.hasKey && hasMic()
    private val idle get() = engine.phase == Phase.IDLE
    internal var archive: JournalScreens = JournalScreens(this)
    private lateinit var page: LinearLayout
    private lateinit var outer: FrameLayout
    private lateinit var dock: FrameLayout
    private lateinit var navHost: FrameLayout
    private lateinit var nav: LinearLayout
    private var compact = false
    private val selected get() = take.selected
    private lateinit var scroll: ScrollView
    private lateinit var wave: Wave
    private lateinit var mic: ImageView
    private lateinit var status: TextView
    private lateinit var caption: TextView
    private lateinit var shortcuts: LinearLayout
    private lateinit var controls: LinearLayout
    private lateinit var recordingHint: TextView
    private lateinit var taking: LinearLayout
    private lateinit var clock: TextView
    private lateinit var dial: RecordingClock
    private lateinit var recordingMessage: TextView
    private lateinit var menus: LinearLayout
    private lateinit var below: LinearLayout
    private var awaitingMic = false
    private var seenBubble = false
    private val recheck = Runnable {
        if (!isFinishing && !isDestroyed && idle && seenBubble != bubbleReady) drawPage()
    }
    private var intercept = false
    private val pageBack = OnBackInvokedCallback { navigateBack() }

    internal fun navigateBack() {
        when {
            !idle -> cancel()
            selected != Page.DICTATE -> selectPage(Page.DICTATE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setRecentsScreenshotEnabled(false)
        window.setDecorFitsSystemWindows(false)
        take.screen = this
        take.selected = savedInstanceState?.getString("page")?.let { name ->
            Page.entries.firstOrNull { it.name == name }
        } ?: take.selected
        archive.showingNotes = savedInstanceState?.getBoolean("notes") ?: take.showingNotes
        phrases.selectedSnippets = savedInstanceState?.getBoolean("snippets") ?: false
        val root = column().apply {
            setBackgroundColor(paper)
            setOnApplyWindowInsetsListener { v, insets ->
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime())
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom)
                WindowInsets.CONSUMED
            }
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            isFillViewport = true
        }
        outer = FrameLayout(this)
        scroll.addView(outer, FrameLayout.LayoutParams(FILL, WRAP))
        dock = FrameLayout(this)
        navHost = FrameLayout(this).apply { setBackgroundColor(white) }
        root.put(scroll, h = 0, weight = 1f)
        root.put(dock)
        root.put(navHost)
        setContentView(root)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Only page identity is suitable for process persistence.
        outState.putString("page", selected.name)
        outState.putBoolean("notes", archive.showingNotes)
        outState.putBoolean("snippets", phrases.selectedSnippets)
        super.onSaveInstanceState(outState)
    }

    internal var onAlertSettingsReturn: (() -> Unit)? = null
    internal var onAlertPermission: (() -> Unit)? = null

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == FIRST_ALERT_PERMISSION && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            val alerts = LocalAlerts(this)
            if (!prefs.hasKey) alerts.set(Alert.SETUP, true)
            alerts.set(Alert.WEEK, true)
            UpdateAlerts(this).refresh()
        }
        if (requestCode == ALERT_PERMISSION) {
            val reply = onAlertPermission
            onAlertPermission = null
            reply?.invoke()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    internal fun showingLibrary() = selected == Page.LIBRARY

    private fun openAlert() {
        val alert = Alert.entries.find { it.action == intent?.action } ?: return
        intent.action = null
        if (!idle || dialogs.showing) return
        when (alert) {
            Alert.SETUP -> if (!prefs.hasKey) {
                selectPage(Page.DICTATE)
                dialogs.setupProvider()
            }
            Alert.WEEK -> {
                selectPage(Page.LIBRARY)
                archive.openStats()
            }
            Alert.TIP -> if (prefs.hasKey) {
                selectPage(Page.DICTATE)
                selectMode(true)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        DailyUpdates.run(this) {
            if (!isFinishing && !isDestroyed && selected == Page.SETTINGS && !dialogs.showing) refreshPage()
        }
        drawPage()
        take.draft?.let {
            take.draft = null
            archive.editor(it)
        }
        archive.refreshVoice()
        onAlertSettingsReturn?.let { reply ->
            onAlertSettingsReturn = null
            reply()
        }
        val alerts = LocalAlerts(this)
        alerts.refresh()
        if (intent?.action == Intent.ACTION_VIEW || intent?.action == Intent.ACTION_SEND) {
            val uri = if (intent.action == Intent.ACTION_VIEW) intent.data
                else intent.getParcelableExtra(Intent.EXTRA_STREAM, android.net.Uri::class.java)
            intent.action = null
            if (idle && !dialogs.showing && uri?.scheme == "content" && uri.authority != "$packageName.transfer") {
                transfer.receive(uri)
            }
        }
        openAlert()
        if (idle && !dialogs.showing) offerNotifications(alerts)
        scroll.postDelayed(recheck, 800)
    }

    override fun onRetainNonConfigurationInstance(): Any {
        take.showingNotes = archive.showingNotes
        take.draft = archive.currentDraft()
        take.offsets[selected.ordinal] = scroll.scrollY
        return take
    }
    override fun onStop() {
        scroll.removeCallbacks(recheck)
        archive.stopVoice()
        if (!isChangingConfigurations && !idle) {
            take.problem = getString(R.string.home_background_cancel)
            take.revising = false
            engine.cancel()
        }
        super.onStop()
    }

    override fun onDestroy() {
        archive.disposeVoice()
        dialogs.close()
        if (take.screen === this) take.screen = null
        if (!isChangingConfigurations) engine.cancel()
        catchBack(false)
        super.onDestroy()
    }

    private fun catchBack(active: Boolean) {
        if (active == intercept) return
        intercept = active
        if (active) onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT, pageBack)
        else onBackInvokedDispatcher.unregisterOnBackInvokedCallback(pageBack)
    }

    internal fun resetError() {
        take.problem = null
        drawPage()
    }

    private fun FrameLayout.center(view: View) {
        removeAllViews()
        addView(view, FrameLayout.LayoutParams(minOf(dp(560), resources.displayMetrics.widthPixels),
            WRAP, Gravity.CENTER_HORIZONTAL))
    }

    internal fun selectPage(next: Page) {
        if (!idle) return
        if (next == selected) {
            scroll.smoothScrollTo(0, 0)
            return
        }
        dialogs.close()
        take.offsets[selected.ordinal] = scroll.scrollY
        take.selected = next
        renderPage()
    }

    internal fun isPageCurrent(body: LinearLayout) = body === page && !isDestroyed && !isFinishing
    internal fun refreshPage() = drawPage()
    internal fun drawPage() {
        if (::page.isInitialized) take.offsets[selected.ordinal] = scroll.scrollY
        renderPage()
    }

    private fun renderPage() {
        // Invalidate a draft even if the provider was changed from another tab.
        if (take.writing?.valid(this) == false) {
            take.writing = null
            take.revising = false
        }
        if (idle && !prefs.hasKey) take.compose = false
        val inset = if (resources.configuration.screenWidthDp < 355) 14 else 20
        val body = column().apply {
            tag = "sesle-page-" + selected.name.lowercase()
            pad(inset, 14)
            isFocusableInTouchMode = true
            accessibilityPaneTitle = getString(selected.title)
        }
        page = body
        outer.center(body)
        body.requestFocus()
        dock.removeAllViews()
        nav = navigation(selected, ::selectPage)
        navHost.center(nav)
        seenBubble = bubbleReady
        catchBack(!idle || selected != Page.DICTATE)
        val y = take.offsets[selected.ordinal]
        fun restore() {
            if (isPageCurrent(body)) {
                scroll.scrollTo(0, 0)
                if (y > 0) scroll.post { if (isPageCurrent(body)) scroll.scrollTo(0, y) }
            }
        }
        if (selected == Page.DICTATE) {
            if (take.compose) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            renderDictation(inset)
        } else {
            // Notes, search queries and history are private even outside a sheet.
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            body.put(label(getString(if (selected == Page.LIBRARY) R.string.journal_title else R.string.home_settings),
                30, ink, true).apply { letterSpacing = -.038f; isAccessibilityHeading = true; pad(2, 6) })
            if (selected == Page.LIBRARY) return archive.renderPage(body, ::restore)
            settingsPage(body)
        }
        restore()
    }

    private fun renderDictation(inset: Int): Unit = with(page) {
        val config = resources.configuration
        val showMic = ready || !idle
        val fixed = config.screenHeightDp >= 580 && config.fontScale <= 1.35f
        compact = config.screenHeightDp < 700 || config.fontScale > 1.15f
        put(row().apply {
            put(ImageView(context).apply {
                setBackgroundResource(R.drawable.mark_background)
                setImageResource(R.drawable.mark)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, 40, 40)
            put(label(getString(R.string.home_app_name), 28, ink, true).apply {
                letterSpacing = -.045f
                isAccessibilityHeading = true
            }, 0, weight = 1f, left = 10)
            menus = row().apply {
                if (!showMic) put(row().apply {
                    pad(11, 6)
                    minimumHeight = dp(48)
                    background = shape(white, 22, rule)
                    put(icon(R.drawable.globe, green), 19, 19)
                    val current = appLanguageName()
                    if (config.screenWidthDp >= 350 && config.fontScale <= 1.15f)
                        put(label(current, 14, ink, true), WRAP, left = 6)
                    contentDescription = getString(R.string.app_language) + ", " + current
                    press { dialogs.appLanguage() }
                }, WRAP)
                put(tool(R.drawable.help, getString(R.string.home_help)) { if (idle) dialogs.help() }.apply {
                    background = shape(white, 24, rule)
                    pad(12)
                }, 48, 48, left = 8)
            }
            put(menus, WRAP)
        })
        below = column()
        taking = column().apply {
            gravity = Gravity.CENTER_HORIZONTAL
            val diameter = if (compact) 136 else 212
            clock = label("00:00", if (compact) 31 else 52, ink, true).apply {
                maxLines = 1
                // Fit the dial even with accessibility font scaling or wider system typefaces.
                val maxWidth = dp(diameter - 50).toFloat()
                val measured = paint.measureText("00:00")
                if (measured > maxWidth) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,
                    textSize * maxWidth / measured)
                gravity = Gravity.CENTER
                letterSpacing = -.03f
                fontFeatureSettings = "tnum"
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_NONE
            }
            dial = RecordingClock(context).apply {
                addView(clock, FrameLayout.LayoutParams(dp(diameter - 46), dp(diameter / 2), Gravity.CENTER))
            }
            put(dial, diameter, diameter, top = if (compact) 8 else 30)
            recordingMessage = prose("", dim, 17).apply { gravity = Gravity.CENTER }
            put(recordingMessage, top = if (compact) 6 else 20)
            visibility = View.GONE
        }
        if (showMic) {
            // Leave more of the draft visible once Revise replaces the mic as the next action.
            val recorder = recorderPanel(compact || (take.compose && take.writing != null))
            if (fixed) dock.center(column().apply {
                setPadding(dp(inset), dp(6), dp(inset), dp(12))
                put(recorder)
            }) else put(recorder, top = 12)
        }
        put(taking)
        put(below)
        with(below) {
            if (!showMic) {
                put(welcome(), top = 14)
                setup()
            }
            take.problem?.let { errorBanner(it) }
            val composing = take.compose && showMic
            val compactIntro = composing && compact && take.writing == null
            if (composing) composition() else take.result?.let { put(transcript(it), top = 10) }
            if (showMic) {
                if (bubbleReady && DictationService.isSnoozed(context)) {
                    put(primary(getString(R.string.bubble_resume), R.drawable.play) {
                        DictationService.resumeBubble(context)
                        drawPage()
                    }, top = 12)
                }
                if (!composing && take.result == null && take.problem == null) {
                    val prompt = !getPreferences(MODE_PRIVATE).getBoolean("bubbleTipDismissed", false)
                    if (!bubbleReady && prompt) bubbleCard()
                    else {
                        put(column().apply {
                            gravity = Gravity.CENTER_HORIZONTAL
                            pad(4, if (compact) 4 else 16)
                            put(VoiceArt(context, dark = false), FILL, if (compact) 64 else 96)
                            put(label(getString(R.string.nav_result_hint), 20, ink, true).apply {
                                gravity = Gravity.CENTER
                            }, top = 10)
                            put(prose(getString(R.string.nav_result_copy), size = 14).apply {
                                gravity = Gravity.CENTER
                            }, top = 5)
                        }, top = 10)
                    }
                }
                if (!composing && idle) weeklyOffer(this)
                if (compactIntro) put(privacy(), top = 8)
                put(modelRow(), top = 12)
            }
            if (compactIntro) {
                put(prose(getString(R.string.compose_bubble), dim, 14), top = 12)
            } else {
                put(privacy(), top = if (showMic) 8 else 14)
            }
        }
        if (showMic) phaseChanged(engine.phase)
        if (engine.phase == Phase.RECORDING && take.second >= 0) meter(take.second, 0f)
    }

    private fun LinearLayout.composition() {
        val writing = take.writing
        if (writing == null) {
            put(composeIntro(compact), top = 12)
            return
        }
        // Keep the revision disclosure above the action even for long drafts.
        put(privacyLine(composeNotice(prefs)), top = 6)
        put(draftReview(writing, onRevise = { onMicTap(writing) }, onClose = {
            if (idle && take.writing === writing) {
                take.writing = null
                resetHome()
            }
        }, onSave = { text -> saveNote(text) }), top = 8)
    }

    private fun privacy(): LinearLayout {
        val model = prefs.model
        val message = when {
            prefs.quickStart -> getString(R.string.quick_defaults)
            !prefs.hasKey -> getString(R.string.guide_intro)
            !take.compose || !ready -> model.notice(this, prefs.cleanup, prefs.writer(WritingTask.EDIT))
            take.writing != null -> model.notice(this, false)
            else -> model.notice(this, false) + " " + composeNotice(prefs)
        }
        return privacyLine(if (ready) message else "$message ${getString(R.string.journal_default)}")
    }

    private fun privacyLine(notice: String) = row().apply {
        gravity = Gravity.TOP
        pad(4, 4)
        put(icon(R.drawable.shield, dim), 18, 18, top = 1)
        put(prose(notice, dim, 13), 0, weight = 1f, left = 8)
    }

    private fun resetHome() {
        take.problem = null
        take.offsets[Page.DICTATE.ordinal] = 0
        renderPage()
    }

    private fun selectMode(compose: Boolean) {
        if (!idle || selected != Page.DICTATE || take.compose == compose) return
        take.compose = compose
        resetHome()
    }

    private fun welcome() = column().apply {
        background = forest()
        pad(if (compact) 16 else 21, if (compact) 14 else 19)
        gravity = Gravity.CENTER_HORIZONTAL
        if (!compact) put(VoiceArt(context, dark = true), FILL, 90)
        put(label(getString(R.string.home_welcome), if (compact) 25 else 28, white, true).apply {
            letterSpacing = -.035f
            gravity = Gravity.CENTER
        }, top = if (compact) 0 else 10)
        val missingKey = !prefs.hasKey
        val intro = if (missingKey) R.string.key_intro else R.string.home_welcome_body
        put(prose(getString(intro), light, 15).apply {
            gravity = Gravity.CENTER
        }, top = 7)
        val next = when {
            !missingKey -> R.string.home_microphone
            prefs.quickStart -> R.string.quick_start
            else -> R.string.home_choose_provider
        }
        put(primary(getString(next), if (missingKey) R.drawable.key else R.drawable.mic) {
            if (missingKey) dialogs.setupProvider() else microphone()
        }.apply {
            background = wash(0xFFFFAC8F.toInt(), coral, 17)
        }, top = if (compact) 12 else 18)
        if (prefs.quickStart) put(prose(getString(R.string.quick_subtitle), light, 14).apply {
            gravity = Gravity.CENTER
        }, top = 10)
    }

    private fun LinearLayout.setup() {
        val count = listOf(prefs.hasKey, hasMic()).count { it }
        put(row().apply {
            put(section(getString(R.string.home_setup)), 0, weight = 1f)
            put(label(getString(R.string.home_progress, count), 14, dim, true).apply {
                contentDescription = getString(R.string.home_progress_description, count)
            }, WRAP)
            repeat(2) { put(View(context).apply {
                background = shape(if (it < count) green else 0xFFD8DFDA.toInt(), 3)
            }, 23, 6, left = 5) }
        }, top = 20)
        put(column().apply {
            background = shape(white, 22, rule)
            if (prefs.hasKey) {
                put(option(R.drawable.key, getString(R.string.home_api_keys),
                    getString(R.string.home_manage_connections), done = true) { dialogs.connections() })
                divider()
            } else {
                if (prefs.quickStart) {
                    put(option(R.drawable.settings, getString(R.string.other_provider),
                        getString(R.string.other_provider_hint)) {
                        dialogs.providerPicker(true, dialogs::close)
                    })
                    divider()
                }
                put(micOption())
                divider()
            }
            put(option(R.drawable.play, getString(R.string.home_demo),
                getString(R.string.home_demo_hint)) { dialogs.demo() })
        }, top = 11)
    }

    private fun micOption() = option(R.drawable.mic, getString(R.string.home_microphone),
        getString(if (hasMic()) R.string.home_mic_granted else R.string.home_mic_allow),
        hasMic(), prefs.hasKey) { microphone() }

    private fun modelRow() = row().apply {
        background = shape(white, 20, rule)
        pad(14, 11)
        val model = prefs.model
        put(providerBadge(model.provider), 40, 40)
        put(column().apply {
            val task = writingTask(take.compose, take.writing != null, prefs.cleanup)
            put(label(getString(R.string.provider_model), 13, dim, true))
            val limit = getString(if (model == Model.LIVE) R.string.home_live_limit else R.string.home_limit, LIMIT / 60)
            put(label(model.title, 15, ink, true), top = 3)
            if (task != null) {
                val writer = prefs.writer(task)
                val target = if (writer.provider == model.provider) writer.modelName else writer.summary
                put(label(getString(task.label) + " · " + target, 13, green), top = 3)
            }
            put(label(limit, 13, dim), top = 3)
        }, 0, weight = 1f, left = 11)
        put(icon(R.drawable.right, dim), 19, 19, left = 6)
        press { dialogs.models() }
    }

    private fun LinearLayout.bubbleCard() {
        put(column().apply {
            background = wash(0xFFDAF1E6.toInt(), 0xFFE6F1E7.toInt())
            pad(16, if (compact) 8 else 13)
            put(row().apply {
                put(label(getString(R.string.home_bubble_card_title), 20, ink, true), 0, weight = 1f)
                put(tool(R.drawable.close, getString(R.string.nav_hide_tip), dim) {
                    getPreferences(MODE_PRIVATE).edit().putBoolean("bubbleTipDismissed", true).apply()
                    drawPage()
                }, 48, 48)
            })
            put(row().apply {
                put(prose(getString(R.string.home_bubble_card_body), 0xFF375C52.toInt(), 15), 0, weight = 1f)
                if (!compact) put(BubblePreview(context), 96, 71, left = 8)
            })
            put(primary(getString(R.string.home_bubble_setup), R.drawable.bubble, white) { dialogs.bubble() }, top = 13)
        }, top = 14)
    }

    private fun LinearLayout.errorBanner(reason: String) {
        put(row().apply {
            background = shape(0xFFFFE7DC.toInt(), 18)
            setPadding(dp(14), dp(6), dp(4), dp(6))
            put(icon(R.drawable.alert, rust), 22, 22)
            put(prose(reason, rust, 14).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE },
                0, weight = 1f, left = 10)
            put(tool(R.drawable.close, getString(R.string.home_dismiss), rust) { resetError() }, 48, 48)
        }, top = 13)
    }

    private fun transcript(result: Transcript): LinearLayout = column().apply {
        background = shape(white, 22, rule)
        pad(16, 12)
        put(row().apply {
            put(icon(R.drawable.waveform, green), 23, 23)
            put(section(if (result.rawFallback) getString(R.string.home_raw_title) else getString(R.string.home_latest)), 0, weight = 1f, left = 8)
            put(tool(R.drawable.trash, getString(R.string.home_delete), dim) {
                dialogs.deleteText { take.result = null; take.elapsed = null; drawPage() }
            }, 48, 48)
        })
        val output = prose(result.text, ink, 19).apply {
            letterSpacing = -.009f
            setTextIsSelectable(true)
            isSaveEnabled = false
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        lateinit var acknowledge: () -> Unit
        val copy = primary(getString(R.string.home_copy), R.drawable.copy, coral, ink) {
            runCatching { copyPrivate(output.text.toString()) }
                .onSuccess { acknowledge() }
                .onFailure { toast(getString(R.string.home_copy_failed)) }
        }
        val copyText = copy.getChildAt(1) as TextView
        val copyIcon = copy.getChildAt(0) as ImageView
        if (compact) copy.pad(7, 12)
        fun copied(value: Boolean) {
            copy.background = shape(if (value) mint else coral, 17)
            copyText.text = if (value) getString(R.string.home_copied) else getString(R.string.home_copy)
            copy.contentDescription = copyText.text
            copyIcon.setImageResource(if (value) R.drawable.check else R.drawable.copy)
        }
        val reset = Runnable { copied(false) }
        acknowledge = {
            copied(true)
            copy.removeCallbacks(reset)
            copy.postDelayed(reset, 1700)
        }
        result.original?.let { first ->
            if (take.original) output.text = first
            put(tabs(getString(R.string.home_edited), getString(R.string.home_original), take.original) { raw ->
                take.original = raw
                copied(false)
                output.text = if (raw) first else result.text
            }, top = 4)
        }
        if (result.rawFallback) put(prose(getString(R.string.home_edit_failed), rust, 14), top = 4)
        put(row().apply {
            put(copy, 0, weight = 1f)
            put(tool(R.drawable.note, getString(R.string.journal_save_as_note)) {
                saveNote(output.text.toString())
            }.apply { background = shape(mint, 17) }, 52, 52, left = 8)
            put(tool(R.drawable.share, getString(R.string.home_share)) {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, output.text.toString())
                }
                runCatching { startActivity(Intent.createChooser(send, null)) }
                    .onFailure { toast(getString(R.string.home_share_failed)) }
            }.apply { background = shape(paper, 17) }, 52, 52, left = 10)
        }, top = 10)
        put(output, top = 17)
        take.elapsed?.let { (model, ms) ->
            val duration = if (ms < 1000) getString(R.string.home_duration_ms, ms)
                else getString(R.string.home_duration_seconds, ms / 1000.0)
            val timing = getString(R.string.home_timing, model.title, duration)
            put(label(timing, 13, dim).apply {
                contentDescription = getString(R.string.home_timing_description, timing)
            }, top = 12)
        }
    }

    private fun recorderPanel(compact: Boolean) = column().apply {
        background = forest()
        pad(if (compact) 10 else 14, if (compact) 8 else 11)
        gravity = Gravity.CENTER_HORIZONTAL
        controls = recordingMode(take.compose, ::selectMode)
        recordingHint = label("", 14, light, true).apply { gravity = Gravity.CENTER }
        put(FrameLayout(context).apply {
            addView(controls, FrameLayout.LayoutParams(FILL, WRAP))
            addView(recordingHint, FrameLayout.LayoutParams(FILL, WRAP, Gravity.CENTER))
        })
        wave = Wave(context)
        mic = icon(R.drawable.mic, ink, getString(R.string.home_start)).apply {
            pad(if (compact) 20 else 23)
            background = speechButton()
            press(48) { onMicTap() }
            touchFeedback()
        }
        val meter = FrameLayout(context).apply {
            addView(wave, FrameLayout.LayoutParams(FILL, FILL))
            val diameter = dp(if (compact) 78 else 88)
            addView(mic, FrameLayout.LayoutParams(diameter, diameter, Gravity.CENTER))
        }
        status = label("", if (compact) 18 else 21, white, true).apply {
            gravity = Gravity.CENTER
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        caption = label("", 14, light).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            pad(12, 4)
        }
        shortcuts = recordingOptions(compact, take.compose)
        val footer = FrameLayout(context).apply {
            addView(shortcuts, FrameLayout.LayoutParams(FILL, WRAP))
            addView(caption, FrameLayout.LayoutParams(FILL, WRAP, Gravity.CENTER))
        }
        if (compact) {
            put(row().apply {
                put(meter, 110, 112)
                put(column().apply {
                    put(status)
                    put(footer, top = 5)
                }, 0, weight = 1f, left = 4)
            })
        } else {
            put(meter, FILL, 132)
            put(status)
            put(footer, top = 10)
        }
    }

    private fun onMicTap(revision: WritingDraft? = null) {
        if (revision != null && (!idle || !take.compose || take.writing !== revision || !revision.valid(this))) return
        mic.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        when {
            engine.phase == Phase.RECORDING -> engine.stop()
            !idle -> cancel()
            !prefs.hasKey -> dialogs.setupProvider()
            !hasMic() -> microphone()
            else -> {
                take.problem = null
                take.revising = revision != null
                if (take.compose) engine.startCompose(revision?.pair) else engine.start()
            }
        }
    }

    private fun cancel() {
        if (idle) return
        take.revising = false
        engine.cancel()
        drawPage()
        toast(getString(R.string.home_cancelled))
    }

    override fun phaseChanged(phase: Phase) {
        if (!::wave.isInitialized || !::below.isInitialized) return
        val free = phase == Phase.IDLE
        val recording = phase == Phase.RECORDING
        catchBack(!free)
        nav.visibility = if (free) View.VISIBLE else View.INVISIBLE
        window.run {
            if (free) clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        below.visibility = if (free) View.VISIBLE else View.GONE
        taking.visibility = if (free) View.GONE else View.VISIBLE
        recordingMessage.text = if (free) "" else getString(when {
            take.revising -> R.string.compose_revising
            take.compose && recording -> R.string.compose_hint
            take.compose -> R.string.compose_mode
            recording -> R.string.nav_speak_hint
            else -> R.string.nav_result_hint
        })
        if (recording) { dial.second = 0; clock.text = timer(0) }
        dial.visibility = if (recording || take.second >= 0) View.VISIBLE else View.GONE
        navHost.setBackgroundColor(if (free) white else paper)
        menus.visibility = if (free) View.VISIBLE else View.INVISIBLE
        recordingHint.text = when {
            free -> ""
            phase == Phase.FORMATTING && take.compose -> prefs.writer(if (take.revising) WritingTask.REVISE else WritingTask.COMPOSE).summary
            phase == Phase.FORMATTING -> prefs.writer(WritingTask.EDIT).summary
            !recording -> prefs.model.title
            prefs.model == Model.LIVE -> getString(R.string.home_live_active)
            else -> getString(R.string.home_send_after)
        }
        recordingHint.visibility = if (free) View.GONE else View.VISIBLE
        status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        controls.visibility = if (free) View.VISIBLE else View.INVISIBLE
        shortcuts.visibility = if (free) View.VISIBLE else View.INVISIBLE
        caption.visibility = if (free) View.GONE else View.VISIBLE
        wave.phase = phase
        awaitingMic = recording
        if (recording) { wave.amplitude = 0f; wave.seconds = 0 }
        mic.setImageResource(when {
            free -> R.drawable.mic
            recording -> R.drawable.stop
            else -> R.drawable.waveform
        })
        mic.isEnabled = free || recording
        val composeAction = getString(if (take.writing == null) R.string.compose_start else R.string.compose_new)
        mic.contentDescription = when {
            free && take.compose -> composeAction
            free -> getString(R.string.home_start)
            recording && take.compose -> getString(R.string.compose_stop)
            recording -> getString(R.string.home_stop)
            else -> null
        }
        status.text = when (phase) {
            Phase.IDLE -> if (take.compose) composeAction else getString(R.string.home_ready)
            Phase.RECORDING -> getString(R.string.home_opening)
            Phase.TRANSCRIBING -> getString(R.string.home_transcribing)
            Phase.FORMATTING -> getString(if (take.compose) R.string.compose_working else R.string.home_editing)
        }
        caption.text = if (free) "" else getString(R.string.home_cancel)
        caption.setTextColor(coral)
        caption.setOnClickListener(null)
        caption.isClickable = false
        caption.isFocusable = false
        if (!free) {
            caption.press { cancel() }
            scroll.scrollTo(0, 0)
        }
    }

    override fun meter(seconds: Int, amplitude: Float) {
        if (!::wave.isInitialized) return
        if (wave.seconds != seconds || awaitingMic) {
            awaitingMic = false
            val remaining = (LIMIT - seconds).coerceAtLeast(0)
            if (remaining == 60) mic.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            status.accessibilityLiveRegion = if (seconds == 0 || remaining == 10)
                View.ACCESSIBILITY_LIVE_REGION_POLITE else View.ACCESSIBILITY_LIVE_REGION_NONE
            status.text = if (remaining <= 10) {
                resources.getQuantityString(R.plurals.home_remaining, remaining, remaining)
            } else getString(if (take.compose) R.string.compose_stop else R.string.home_listening)
            clock.text = timer(seconds)
            dial.second = seconds
            wave.seconds = seconds
        }
        wave.amplitude = amplitude
    }

    override fun finished(result: Transcript) {
        take.result = result
        take.original = false
        take.problem = null
        take.offsets[Page.DICTATE.ordinal] = 0
        renderPage()
    }
    override fun composed(result: DraftPair) {
        take.accept(result)
        renderPage()
    }
    override fun failed(reason: String) {
        take.revising = false
        take.problem = reason
        take.offsets[Page.DICTATE.ordinal] = 0
        renderPage()
    }

    internal fun microphone(flow: Panels = dialogs) {
        flow.close()
        if (hasMic() || (getPreferences(MODE_PRIVATE).getBoolean("asked", false) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO))) {
            flow.micAccess()
        } else {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        }
    }

    internal fun androidSettings(app: Boolean) {
        val settings = if (app) Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            else Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
        runCatching { startActivity(settings) }.onFailure { toast(getString(R.string.home_permissions)) }
    }
}
