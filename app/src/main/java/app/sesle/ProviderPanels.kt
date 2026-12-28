package app.sesle

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.sesle.speech.*

internal val Model.editProvider get() = if (worker) "Cloudflare Workers AI" else provider.title

internal fun Model.notice(context: Context, cleanup: Boolean, writer: WritingRoute? = null): String = with(context) {
    val route = when {
        this@notice == Model.LIVE -> getString(R.string.live_notice)
        provider == Provider.OPENROUTER -> getString(R.string.writer_ai_notice)
        worker -> getString(R.string.worker_notice, title.substringBefore(" ·"))
        else -> getString(R.string.direct_notice, provider.title)
    }
    if (cleanup)
        "$route " + getString(R.string.cleanup_notice, writer?.service ?: editProvider) else route
}

private val Provider.defaultModel get() = when (this) {
    Provider.ANTHROPIC -> error("No audio model for Claude")
    Provider.GROQ -> Model.TURBO
    Provider.GEMINI -> Model.GEMINI_LITE
    Provider.OPENAI -> Model.OPENAI_FULL
    Provider.OPENROUTER -> Model.OR_TURBO
    Provider.CLOUDFLARE -> Model.CF_DIRECT
    Provider.WORKER -> Model.CF_TURBO
}

private val Provider.introduction get() = when (this) {
    Provider.ANTHROPIC -> R.string.writer_cost_only
    Provider.GROQ -> R.string.guide_groq
    Provider.GEMINI -> R.string.guide_gemini
    Provider.OPENAI -> R.string.guide_openai
    Provider.OPENROUTER -> R.string.router_guide
    Provider.CLOUDFLARE -> R.string.cf_guide
    Provider.WORKER -> R.string.guide_worker
}

private val Model.description get() = when (this) {
    Model.TURBO, Model.OR_TURBO -> R.string.guide_turbo
    Model.FULL, Model.OR_FULL -> R.string.guide_full
    Model.GEMINI_LITE -> R.string.guide_lite
    Model.GEMINI_FLASH -> R.string.guide_flash
    Model.OPENAI_FULL -> R.string.guide_transcribe
    Model.CF_DIRECT, Model.CF_TURBO -> R.string.guide_cf
    Model.SCRIBE -> R.string.guide_scribe
    Model.LIVE -> R.string.stream_mode
}

internal data class Mark(val image: Int, val color: Int, val tint: Int)

internal val Provider.mark get() = when (this) {
    Provider.ANTHROPIC -> Mark(R.drawable.provider_claude, 0xFFAA4825.toInt(), 0xFFFDE8DF.toInt())
    Provider.GROQ -> Mark(R.drawable.provider_groq, 0xFFD14924.toInt(), 0xFFFFE7DD.toInt())
    Provider.OPENROUTER -> Mark(R.drawable.provider_openrouter, 0xFF334C98.toInt(), 0xFFE7ECFF.toInt())
    Provider.OPENAI -> Mark(R.drawable.provider_openai, ink, mint)
    Provider.GEMINI -> Mark(R.drawable.provider_gemini, 0xFF5857BD.toInt(), 0xFFE9E9FF.toInt())
    Provider.CLOUDFLARE, Provider.WORKER -> Mark(R.drawable.provider_cloudflare, 0xFFAC570B.toInt(), 0xFFFFECCE.toInt())
}

internal fun Context.providerBadge(provider: Provider) = badge(provider.mark, 40)

private fun Context.badge(mark: Mark, size: Int, inverted: Boolean = false) =
    icon(mark.image, mark.color).apply {
        background = shape(if (inverted) white else mark.tint, size / 3)
        pad(size / 4)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

/** Provider names remain visible everywhere. The check marks a saved or active choice. */
internal fun Context.pickerRow(
    title: String, detail: String, checked: Boolean, active: Boolean = checked,
    mark: Mark? = null, onTap: () -> Unit
) = row().apply {
    val compact = resources.configuration.run { screenWidthDp < 355 || fontScale > 1.25f }
    val gap = if (compact) 9 else 12
    val size = if (compact) 36 else 44
    pad(if (compact) 12 else 15, 15)
    background = if (active) shape(mint, 20, green) else shape(white, 20, rule)
    if (mark != null) put(badge(mark, size, active), size, size)
    put(column().apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        put(label(title, if (mark == null) 16 else 17, ink, true).apply { letterSpacing = -.015f })
        put(label(detail, 14, if (active) green else dim), top = 4)
    }, 0, weight = 1f, left = if (mark == null) 0 else gap)
    val end = if (checked) icon(R.drawable.check, white).apply {
        background = shape(green, 12)
        pad(3)
    } else icon(R.drawable.right, muted)
    put(end, 22, 22, left = gap)
    contentDescription = if (checked) "$title. $detail. ${getString(R.string.complete)}" else "$title. $detail"
    isSelected = active
    press(20, onTap)
}

internal val Preferences.quickStart get() = model == Model.TURBO && !hasKey &&
    plan.pinned.isEmpty() && Provider.entries.none { connected(it) }

internal fun Panels.setupProvider(): Unit {
    if (prefs.quickStart) key(Model.TURBO, simple = true)
    else providerPicker(guided = true, ::close)
}

internal fun Panels.providerPicker(guided: Boolean, back: () -> Unit): Unit =
    panel(getString(R.string.home_choose_provider), back) {
        val here = { providerPicker(guided, back) }
        val done = if (guided) ({ close() }) else back
        explain(getString(if (guided) R.string.guide_intro else R.string.voice_destinations))
        for (provider in Provider.entries.filter { it != Provider.ANTHROPIC }) {
            val selected = prefs.model.provider == provider && prefs.hasKey
            val model = if (selected) prefs.model else provider.defaultModel
            val hint = if (selected) model.title else getString(provider.introduction)
            val plan = prefs.plan.copy(speech = model, router = prefs.routerOptions)
            val detail = hint + " · " + monthly(plan, prefs.cleanup)
            put(pickerRow(provider.title, detail, selected, mark = provider.mark) {
                when {
                    provider == Provider.OPENROUTER -> key(model, back = here, after = done)
                    !guided || provider == Provider.WORKER -> chooseModel(provider, here, done)
                    prefs.connected(model) -> activate(model, done)
                    else -> key(model, back = here, after = done)
                }
            }, top = 10)
        }
        if (guided) put(prose(getString(R.string.advanced_after), size = 14), top = 12)
        if (prefs.plan.pinned.isNotEmpty()) explain(getString(R.string.writer_pinned_notice))
        if (!guided || Provider.entries.any { prefs.connected(it) }) {
            put(action(getString(R.string.home_api_keys), true) { connections(here) }, top = 14)
        }
    }

private fun Panels.activate(choice: Model, done: () -> Unit) {
    prefs.model = choice
    home.resetError()
    done()
}

private fun Panels.chooseModel(provider: Provider, back: () -> Unit, done: () -> Unit): Unit = panel(provider.title, back) {
    val here = { chooseModel(provider, back, done) }
    explain(getString(R.string.choose_model))
    for (choice in Model.entries.filter { it.provider == provider }) {
        val selected = prefs.model == choice && prefs.connected(choice)
        val plan = prefs.plan.copy(speech = choice)
        val detail = getString(choice.description) + "\n" +
            getString(R.string.writer_following, plan.defaultWriter.modelName) + "\n" + monthly(plan, prefs.cleanup)
        put(pickerRow(choice.title, detail, selected) {
            when {
                choice.worker -> workerNotice(choice, here, done)
                prefs.connected(choice) -> activate(choice, done)
                else -> key(choice, back = here, after = done)
            }
        }, top = 10)
    }
    if (prefs.plan.pinned.isNotEmpty()) explain(getString(R.string.writer_pinned_notice))
}

private fun Panels.workerNotice(choice: Model, back: () -> Unit, done: () -> Unit): Unit = panel(choice.title, back) {
    val next = prefs.plan.copy(speech = choice)
    explain(choice.notice(home, prefs.cleanup, next.writer(WritingTask.EDIT)))
    explain(getString(R.string.writer_following, next.defaultWriter.modelName))
    explain(getString(R.string.worker_warning))
    put(estimateCard(next, prefs.cleanup, true), top = 12)
    if (prefs.needsWorkerUpdate) explain(getString(R.string.worker_upgrade))
    put(action(getString(if (prefs.connected(choice)) R.string.choose else R.string.connect)) {
        if (prefs.connected(choice)) activate(choice, done)
        else key(choice, back = { workerNotice(choice, back, done) }, after = done)
    }, top = 16)
}

internal fun Panels.connections(back: () -> Unit = ::close): Unit =
    panel(getString(R.string.home_api_keys), back) {
        val here = { connections(back) }
        val plan = prefs.plan
        for (provider in Provider.entries) {
            val connected = prefs.connected(provider)
            val active = provider == prefs.model.provider
            val writers = WritingTask.entries.filter { plan.writer(it).provider == provider }
            val roles = buildList {
                if (active && prefs.hasKey) add(getString(R.string.role_speech))
                if (connected) writers.forEach { add(getString(it.label)) }
            }
            val hint = when {
                connected && active && prefs.needsWorkerUpdate && provider == Provider.WORKER -> getString(R.string.worker_upgrade)
                connected && active && !prefs.hasKey -> getString(R.string.writer_invalid)
                roles.isNotEmpty() -> roles.joinToString(" · ")
                connected -> getString(R.string.stored)
                provider == Provider.ANTHROPIC -> getString(R.string.writer_cost_only)
                else -> getString(R.string.no_key)
            }
            put(pickerRow(provider.title, hint, connected, connected && roles.isNotEmpty(), provider.mark) {
                if (provider == Provider.ANTHROPIC || (!active && writers.isNotEmpty())) {
                    val writer = writers.firstOrNull()?.let { plan.writer(it) } ?: provider.writers.first()
                    key(activate = false, writing = writer, back = here, after = here)
                } else {
                    val choice = if (active) prefs.model else provider.defaultModel
                    key(choice, activate = active || !prefs.hasKey, back = here, after = here)
                }
            }, top = 10)
        }
        put(prose(getString(R.string.guide_manage), dim, 14), top = 14)
    }

internal fun Context.providerInput(title: String, placeholder: String, secret: Boolean) = EditText(this).apply {
    inputType = InputType.TYPE_CLASS_TEXT or if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI
    isSingleLine = true
    isSaveEnabled = false
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
        if (secret) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
    setTextColor(ink)
    setHintTextColor(muted)
    typeface = Typeface.DEFAULT
    contentDescription = title
    textSize = 16f
    minimumHeight = dp(52)
    background = shape(white, 14, muted)
    setOnFocusChangeListener { _, focused -> background = shape(white, 14, if (focused) green else muted) }
    pad(14)
    hint = placeholder
}

/** Model changes happen inside the same form so pasted secrets never enter a navigation argument. */
internal fun <T> Context.choiceControl(
    initial: T, values: List<T>, description: String, name: (T) -> String,
    detail: (T) -> String, update: (T) -> Unit
): LinearLayout = column().apply {
    val title = label(name(initial), 15, ink, true)
    val arrow = icon(R.drawable.down, dim)
    val options = column().apply { visibility = View.GONE }
    fun expand(open: Boolean) {
        options.visibility = if (open) View.VISIBLE else View.GONE
        arrow.rotation = if (open) 180f else 0f
    }
    val button = row().apply {
        pad(14, 12)
        background = shape(white, 16, rule)
        put(column().apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            put(title)
            put(label(description, 14, green), top = 4)
        }, 0, weight = 1f)
        put(arrow, 20, 20, left = 8)
        contentDescription = "${name(initial)}. $description"
        press(16) { expand(options.visibility != View.VISIBLE) }
    }
    put(button)
    fun choices(selected: T) {
        options.removeAllViews()
        for (item in values) {
            options.put(pickerRow(name(item), detail(item), selected == item) {
                title.text = name(item)
                button.contentDescription = "${name(item)}. $description"
                expand(false)
                choices(item)
                update(item)
            }, top = 6)
        }
    }
    choices(initial)
    put(options)
}

internal fun Panels.key(
    choice: Model = prefs.model,
    activate: Boolean = true,
    back: () -> Unit = ::close,
    after: () -> Unit = ::close,
    simple: Boolean = false,
    writing: WritingRoute? = null,
    task: WritingTask? = null
) {
    val provider = writing?.provider ?: choice.provider
    val worker = provider == Provider.WORKER
    val direct = provider == Provider.CLOUDFLARE
    val heading = if (direct) provider.title else if (simple) getString(R.string.quick_start) else if (worker) getString(R.string.worker_label) else getString(R.string.key_label, provider.title)
    panel(heading, back) { dialog ->
        var model = choice
        var showPrice: () -> Unit = {}
        val models = Model.entries.filter { it.provider == provider }
        val modelControl = if (activate && !simple && writing == null && !worker && models.size > 1) home.choiceControl(
            choice, models, getString(R.string.guide_change),
            { it.title }, { getString(it.description) }
        ) { model = it; showPrice() } else null
        val router = if (provider == Provider.OPENROUTER && writing == null && activate)
            RouterControls(home, prefs.routerOptions) else null
        val host = home.providerInput(getString(R.string.worker_url), "https://sesle.example.workers.dev", false)
        val info = when (provider) {
            Provider.OPENAI -> R.string.openai_billing
            Provider.OPENROUTER -> R.string.router_billing
            Provider.GEMINI -> R.string.gemini_billing
            Provider.ANTHROPIC -> R.string.writer_auth
            Provider.GROQ -> if (simple) R.string.quick_help else R.string.groq_billing
            Provider.CLOUDFLARE -> R.string.cf_help
            Provider.WORKER -> R.string.worker_instructions
        }
        val mark = provider.mark
        put(column().apply {
            pad(14)
            background = shape(mark.tint, 20)
            put(row().apply {
                if (resources.configuration.run { screenWidthDp >= 350 && fontScale <= 1.3f }) {
                    put(badge(mark, 36, inverted = true), 36, 36)
                }
                put(prose(if (writing == null || worker || direct) getString(info)
                    else getString(R.string.writer_credential, writing.service), ink, 14), 0, weight = 1f, left = if (childCount == 0) 0 else 11)
            })
            if (!worker) {
                val url = requireNotNull(provider.keyUrl)
                put(action(getString(R.string.get_key, provider.title), true) {
                    runCatching { home.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { toast(url) }
                }.apply {
                    minimumHeight = dp(48)
                    background = shape(white, 15)
                    pad(12)
                }, top = 12)
            }
            if (!simple && !prefs.hasKey && writing == null) put(setupReminder(), top = 8)
        }, top = 10)
        if (worker) {
            put(prose(getString(R.string.worker_warning), dim, 14), top = 12)
            put(label(getString(R.string.worker_url), 14, ink, true), top = 12)
            host.setText(prefs.workerUrl.orEmpty())
            if (task != null && prefs.connected(provider)) host.isEnabled = false
            put(host, top = 14)
        }
        val account = if (direct) {
            val title = getString(R.string.cf_account)
            put(label(title, 14, ink, true), top = 12)
            home.providerInput(title, title, false).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                if (prefs.connected(provider)) {
                    val stored = runCatching { prefs.readKey(provider, null) }.getOrNull()
                    setText(stored?.substringBefore('\n', "").orEmpty())
                }
                put(this, top = 7)
            }
        } else null
        val name = if (direct) getString(R.string.cf_token) else if (worker) "SESLE_TOKEN" else getString(R.string.key_label, provider.title)
        put(label(name, 14, ink, true), top = 16)
        val hint = when {
            prefs.canReuse(provider, if (worker) prefs.workerUrl else null) -> getString(R.string.key_reuse)
            worker -> "SESLE_TOKEN"
            else -> getString(R.string.show_key_hint)
        }
        if (simple) put(prose(getString(R.string.key_return), dim, 14), top = 5)
        val field = home.providerInput(name, hint, true)
        // Recheck a saved Worker's capabilities without changing its microphone credential.
        val reuseOnly = worker && task != null && prefs.connected(provider)
        if (reuseOnly) put(prose(getString(R.string.stored), green, 14), top = 7)
        else put(field, top = 7)
        val feedback = prose("", rust, 14).apply {
            background = shape(0xFFFFE9E1.toInt(), 13)
            pad(12, 10)
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        put(feedback, top = 8)
        if (modelControl != null) put(modelControl, top = 12)
        if (writing != null) {
            val purpose = task?.let { getString(it.label) } ?: getString(R.string.writer_cost_only)
            put(label(purpose + " · " + writing.modelName, 15, ink, true), top = 12)
        } else if (provider == Provider.OPENAI) {
            put(label(choice.title, 15, ink, true), top = 14)
            put(prose(getString(R.string.editor_hint, "GPT-6 Luna"), dim, 14), top = 4)
        }
        if (router != null) put(router.view, top = 8)
        if (!simple && writing == null && activate) {
            val summary = prose("", green, 14).apply {
                background = shape(mint, 15)
                pad(12, 10)
            }
            showPrice = {
                val plan = prefs.plan.copy(speech = model, router = router?.options ?: prefs.routerOptions)
                val writer = if (validWritingRoute(plan.defaultWriter.provider, plan.defaultWriter.id))
                    plan.defaultWriter.modelName else getString(R.string.router_id_hint)
                summary.text = listOfNotNull(
                    getString(R.string.writer_following, writer).takeUnless { provider == Provider.OPENAI },
                    getString(R.string.writer_pinned_notice).takeIf { plan.pinned.isNotEmpty() },
                    monthly(plan, prefs.cleanup) + " · " + costBasis()
                ).joinToString("\n")
            }
            router?.onChange = showPrice
            showPrice()
            put(summary, top = 10)
        }
        var cancelRequest: (() -> Unit)? = null
        dialog.setOnDismissListener {
            cancelRequest?.invoke()
            field.text.clear()
            account?.text?.clear()
            host.text.clear()
        }
        fun warn(text: String) {
            feedback.text = text
            feedback.visibility = View.VISIBLE
            feedback.post { feedback.requestRectangleOnScreen(android.graphics.Rect(0, 0, feedback.width, feedback.height)) }
        }
        lateinit var save: TextView
        fun busy(pending: Boolean) {
            host.isEnabled = !pending && !reuseOnly
            save.isEnabled = !pending
            save.alpha = if (pending) .78f else 1f
            account?.isEnabled = !pending
            field.isEnabled = !pending
            modelControl?.visibility = if (pending) View.GONE else View.VISIBLE
            router?.view?.visibility = if (pending) View.GONE else View.VISIBLE
            save.text = getString(if (pending) R.string.checking else R.string.verify)
        }
        val target = if (worker) "Cloudflare Worker" else provider.title
        put(row().apply {
            if (resources.configuration.screenWidthDp >= 350) {
                put(icon(R.drawable.shield, green), 18, 18, top = 1)
                gravity = android.view.Gravity.TOP
            }
            val disclosure = when {
                simple -> getString(R.string.quick_defaults)
                writing != null -> task?.let { getString(it.detail) }.orEmpty()
                else -> choice.notice(home, false)
            }
            put(prose(getString(R.string.verify_help, target) + " " + disclosure, dim, 13),
                0, weight = 1f, left = if (childCount == 0) 0 else 8)
        }, top = 14)
        save = action(getString(R.string.verify)) {
            val entered = field.text.toString().trim()
            val url = if (worker) host.text.toString().trim().trimEnd('/') else null
            if (url != null && !validWorker(url)) return@action warn(getString(R.string.need_host))
            val accountId = account?.text?.toString()?.trim()?.lowercase()
            val key = if (direct && entered.isNotEmpty()) {
                runCatching { CloudflareCredential.pack(accountId.orEmpty(), entered) }
                    .getOrNull() ?: return@action warn(getString(R.string.cf_error))
            } else if (entered.isNotEmpty()) entered else {
                if (!prefs.canReuse(provider, url)) return@action warn(getString(R.string.need_key, provider.title))
                runCatching { prefs.readKey(provider, url) }.getOrNull()
                    ?: return@action warn(getString(R.string.need_key, provider.title))
            }
            if (direct && key.substringBefore('\n') != accountId) return@action warn(getString(R.string.cf_error))
            val selected = model
            val options = router?.options ?: prefs.routerOptions.takeIf { provider == Provider.OPENROUTER && writing == null }
            if (options != null && !validRouterEditor(options.editor))
                return@action warn(getString(R.string.router_id_error))
            val verify: (String) -> Set<String>
            if (writing != null) {
                val check = WritingVerification(writing, url)
                cancelRequest = check::cancel
                verify = check::verify
            } else {
                val session = if (options != null) SpeechSession(selected, url, options.route, options.editor)
                    else SpeechSession(selected, url)
                cancelRequest = session::cancel
                verify = session::verify
            }
            feedback.visibility = View.GONE
            busy(true)
            Thread({
                val result = runCatching { verify(key) }
                val error = (result.exceptionOrNull() as? Exception)?.let(home::errorLabel)
                home.runOnUiThread {
                    if (current(dialog)) {
                        val message = error ?: runCatching {
                            val editors = result.getOrThrow()
                            if (writing == null) prefs.saveVerified(selected, key, url, options, activate, editors)
                            else prefs.saveWriter(writing, key, url, editors, task)
                            null
                        }.getOrElse { getString(R.string.store_failed) }
                        if (message == null) {
                            home.resetError()
                            after()
                            toast(getString(R.string.connected))
                        } else {
                            busy(false)
                            warn(message)
                        }
                    }
                }
            }, "Sesle-verify").start()
        }
        field.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE && save.isEnabled) save.performClick() else false
        }
        put(save, top = 14)
        if (simple) {
            val plan = prefs.plan.copy(speech = Model.TURBO)
            put(prose(monthly(plan, prefs.cleanup) + " · " + costBasis() + "\n" +
                getString(R.string.cost_first), dim, 13), top = 10)
            put(option(R.drawable.settings, getString(R.string.models_advanced), getString(R.string.advanced_hint)) {
                if (save.isEnabled) providerPicker(true) { setupProvider() }
            }.apply { background = shape(white, 18, rule) }, top = 14)
            if (!prefs.hasKey) put(setupReminder(), top = 10)
        }
        if (prefs.connected(provider)) put(action(getString(R.string.remove), true) {
            val returnToKey = { key(model, activate, back, after, simple, writing, task) }
            panel(getString(R.string.remove), returnToKey) {
                explain(getString(R.string.remove_confirm, provider.title))
                explain(getString(R.string.writer_disconnect))
                put(action(getString(R.string.remove_local)) {
                    prefs.forget(provider)
                    home.resetError()
                    if (writing != null && task != null) back() else after()
                }, top = 16)
                put(action(getString(R.string.home_cancel), true, returnToKey), top = 10)
            }
        }.apply { setTextColor(rust) }, top = 14)
    }
}
