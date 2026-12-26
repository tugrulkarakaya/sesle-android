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

internal fun Model.notice(context: Context, cleanup: Boolean): String = with(context) {
    val route = when {
        this@notice == Model.LIVE -> getString(R.string.live_notice)
        provider == Provider.OPENROUTER -> getString(R.string.router_notice)
        worker -> getString(R.string.worker_notice, title.substringBefore(" ·"))
        else -> getString(R.string.direct_notice, provider.title)
    }
    if (cleanup && provider != Provider.OPENROUTER)
        "$route " + getString(R.string.cleanup_notice, editProvider) else route
}

private val Provider.defaultModel get() = when (this) {
    Provider.GROQ -> Model.TURBO
    Provider.GEMINI -> Model.GEMINI_LITE
    Provider.OPENAI -> Model.OPENAI_FULL
    Provider.OPENROUTER -> Model.OR_TURBO
    Provider.WORKER -> Model.CF_TURBO
}

private val Provider.introduction get() = when (this) {
    Provider.GROQ -> R.string.guide_groq
    Provider.GEMINI -> R.string.guide_gemini
    Provider.OPENAI -> R.string.guide_openai
    Provider.OPENROUTER -> R.string.router_guide
    Provider.WORKER -> R.string.guide_worker
}

private val Model.description get() = when (this) {
    Model.TURBO, Model.OR_TURBO -> R.string.guide_turbo
    Model.FULL, Model.OR_FULL -> R.string.guide_full
    Model.GEMINI_LITE -> R.string.guide_lite
    Model.GEMINI_FLASH -> R.string.guide_flash
    Model.OPENAI_FULL -> R.string.guide_transcribe
    Model.CF_TURBO -> R.string.guide_cf
    Model.SCRIBE -> R.string.guide_scribe
    Model.LIVE -> R.string.stream_mode
}

private data class Mark(val image: Int, val color: Int, val tint: Int)

private val Provider.mark get() = when (this) {
    Provider.GROQ -> Mark(R.drawable.provider_groq, 0xFFD14924.toInt(), 0xFFFFE7DD.toInt())
    Provider.OPENROUTER -> Mark(R.drawable.provider_openrouter, 0xFF334C98.toInt(), 0xFFE7ECFF.toInt())
    Provider.OPENAI -> Mark(R.drawable.provider_openai, ink, mint)
    Provider.GEMINI -> Mark(R.drawable.provider_gemini, 0xFF5857BD.toInt(), 0xFFE9E9FF.toInt())
    Provider.WORKER -> Mark(R.drawable.provider_cloudflare, 0xFFAC570B.toInt(), 0xFFFFECCE.toInt())
}

internal fun Context.providerBadge(provider: Provider) = badge(provider.mark, 40)

private fun Context.badge(mark: Mark, size: Int, inverted: Boolean = false) =
    icon(mark.image, mark.color).apply {
        background = shape(if (inverted) white else mark.tint, size / 3)
        pad(size / 4)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

/** Provider names remain visible everywhere. The check marks a saved or active choice. */
private fun Context.pickerRow(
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

internal fun Panels.setupProvider() = providerPicker(guided = true)
internal fun Panels.models() = providerPicker(guided = false)

private fun Panels.providerPicker(guided: Boolean): Unit =
    panel(getString(if (guided) R.string.home_choose_provider else R.string.provider_model)) {
        val here = { providerPicker(guided) }
        explain(getString(if (guided) R.string.guide_intro else R.string.provider_help))
        for (provider in Provider.entries) {
            val selected = prefs.model.provider == provider && prefs.hasKey
            val description = when {
                selected -> prefs.model.title
                guided && prefs.connected(provider) -> getString(R.string.stored)
                guided -> getString(provider.introduction)
                else -> getString(when (provider) {
                    Provider.GROQ -> R.string.groq_hint
                    Provider.GEMINI -> R.string.google_hint
                    Provider.OPENAI -> R.string.openai_hint
                    Provider.OPENROUTER -> R.string.router_guide
                    Provider.WORKER -> R.string.worker_hint
                })
            }
            put(pickerRow(provider.title, description, selected, mark = provider.mark) {
                when {
                    provider == Provider.OPENROUTER -> key(
                        prefs.model.takeIf { it.provider == provider } ?: provider.defaultModel, back = here
                    )
                    !guided || provider == Provider.WORKER -> chooseModel(provider, here)
                    prefs.connected(provider) -> activate(provider.defaultModel)
                    else -> key(provider.defaultModel, back = here)
                }
            }, top = 10)
        }
        if (!guided || Provider.entries.any { prefs.connected(it) }) {
            put(action(getString(R.string.home_api_keys), true) { connections(here) }, top = 14)
        }
    }

private fun Panels.activate(choice: Model) {
    prefs.model = choice
    close()
    home.resetError()
}

private fun Panels.chooseModel(provider: Provider, back: () -> Unit): Unit = panel(provider.title, back) {
    val here = { chooseModel(provider, back) }
    explain(getString(R.string.choose_model))
    for (choice in Model.entries.filter { it.provider == provider }) {
        val selected = prefs.model == choice && prefs.connected(choice)
        put(pickerRow(choice.title, getString(choice.description), selected) {
            when {
                selected -> close()
                choice.worker -> workerNotice(choice, here)
                prefs.connected(provider) -> activate(choice)
                else -> key(choice, back = here)
            }
        }, top = 10)
    }
    if (provider != Provider.WORKER) {
        explain(provider.defaultModel.notice(home, prefs.cleanup))
        if (prefs.cleanup && provider != Provider.GEMINI)
            explain(getString(R.string.editor_hint, provider.defaultModel.editor))
    }
}

private fun Panels.workerNotice(choice: Model, back: () -> Unit): Unit = panel(choice.title, back) {
    explain(choice.notice(home, prefs.cleanup))
    explain(getString(R.string.worker_warning))
    if (prefs.needsWorkerUpdate) explain(getString(R.string.worker_upgrade))
    put(action(getString(if (prefs.connected(choice)) R.string.choose else R.string.connect)) {
        if (prefs.connected(choice)) activate(choice)
        else key(choice, back = { workerNotice(choice, back) })
    }, top = 16)
}

internal fun Panels.connections(back: () -> Unit = ::close): Unit =
    panel(getString(R.string.home_api_keys), back) {
        val here = { connections(back) }
        for (provider in Provider.entries) {
            val connected = prefs.connected(provider)
            val active = provider == prefs.model.provider
            val choice = if (active) prefs.model else provider.defaultModel
            val hint = when {
                connected && active && !prefs.hasKey -> getString(R.string.worker_upgrade)
                connected && active -> choice.title
                connected -> getString(R.string.stored)
                else -> getString(R.string.no_key)
            }
            put(pickerRow(provider.title, hint, connected, connected && active, provider.mark) {
                key(choice, activate = active || !prefs.hasKey, back = here, after = here)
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
    after: () -> Unit = ::close
) {
    val provider = choice.provider
    val worker = choice.worker
    val heading = if (worker) getString(R.string.worker_label) else getString(R.string.key_label, provider.title)
    panel(heading, back) { dialog ->
        var model = choice
        val models = Model.entries.filter { it.provider == provider }
        val modelControl = if (activate && !worker && models.size > 1) home.choiceControl(
            choice, models, getString(R.string.guide_change),
            { it.title }, { getString(it.description) }
        ) { model = it } else null
        val router = if (provider == Provider.OPENROUTER) RouterControls(home, prefs.routerOptions) else null
        val host = home.providerInput(getString(R.string.worker_url), "https://sesle.example.workers.dev", false)
        val info = when (provider) {
            Provider.OPENAI -> R.string.openai_billing
            Provider.OPENROUTER -> R.string.router_billing
            Provider.GEMINI -> R.string.gemini_billing
            Provider.GROQ -> R.string.groq_billing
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
                put(prose(getString(info), ink, 14), 0, weight = 1f, left = if (childCount == 0) 0 else 11)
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
        }, top = 10)
        if (worker) {
            put(prose(getString(R.string.worker_warning), dim, 14), top = 12)
            host.setText(prefs.workerUrl.orEmpty())
            put(host, top = 14)
        }
        val name = if (worker) "SESLE_TOKEN" else getString(R.string.key_label, provider.title)
        put(label(name, 14, ink, true), top = 16)
        val hint = when {
            prefs.canReuse(provider, if (worker) prefs.workerUrl else null) -> getString(R.string.key_reuse)
            worker -> "SESLE_TOKEN"
            else -> getString(R.string.show_key_hint)
        }
        val field = home.providerInput(name, hint, true)
        put(field, top = 7)
        val feedback = prose("", rust, 14).apply {
            background = shape(0xFFFFE9E1.toInt(), 13)
            pad(12, 10)
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        put(feedback, top = 8)
        if (modelControl != null) put(modelControl, top = 12)
        if (provider == Provider.OPENAI) {
            put(label(choice.title, 15, ink, true), top = 14)
            put(prose(getString(R.string.editor_hint, "GPT-6 Luna"), dim, 14), top = 4)
        }
        if (router != null) put(router.view, top = 8)
        var request: SpeechSession? = null
        dialog.setOnDismissListener {
            request?.cancel()
            field.text.clear()
            host.text.clear()
        }
        fun warn(text: String) {
            feedback.text = text
            feedback.visibility = View.VISIBLE
            feedback.post { feedback.requestRectangleOnScreen(android.graphics.Rect(0, 0, feedback.width, feedback.height)) }
        }
        lateinit var save: TextView
        fun busy(pending: Boolean) {
            host.isEnabled = !pending
            save.isEnabled = !pending
            save.alpha = if (pending) .78f else 1f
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
            put(prose(getString(R.string.verify_help, target) + " " + choice.notice(home, prefs.cleanup), dim, 13),
                0, weight = 1f, left = if (childCount == 0) 0 else 8)
        }, top = 14)
        save = action(getString(R.string.verify)) {
            val entered = field.text.toString().trim()
            val url = if (worker) host.text.toString().trim().trimEnd('/') else null
            if (url != null && !validWorker(url)) return@action warn(getString(R.string.need_host))
            val key = if (entered.isNotEmpty()) entered else {
                if (!prefs.canReuse(provider, url)) return@action warn(getString(R.string.need_key, provider.title))
                runCatching { prefs.readKey(provider, url) }.getOrNull()
                    ?: return@action warn(getString(R.string.need_key, provider.title))
            }
            val selected = model
            val options = router?.options
            if (options != null && !validRouterEditor(options.editor))
                return@action warn(getString(R.string.router_id_error))
            val session = if (options != null) SpeechSession(selected, url, options.route, options.editor)
                else SpeechSession(selected, url)
            request = session
            feedback.visibility = View.GONE
            busy(true)
            Thread({
                val error = try {
                    session.verify(key)
                    null
                } catch (e: Exception) { home.errorLabel(e) }
                home.runOnUiThread {
                    if (current(dialog)) {
                        val message = error ?: runCatching { prefs.saveVerified(selected, key, url, options, activate); null }
                            .getOrElse { getString(R.string.store_failed) }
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
        if (prefs.connected(provider)) put(action(getString(R.string.remove), true) {
            val returnToKey = { key(model, activate, back, after) }
            panel(getString(R.string.remove), returnToKey) {
                explain(getString(R.string.remove_confirm, provider.title))
                put(action(getString(R.string.remove_local)) {
                    prefs.forget(provider)
                    home.resetError()
                    after()
                }, top = 16)
                put(action(getString(R.string.home_cancel), true, returnToKey), top = 10)
            }
        }.apply { setTextColor(rust) }, top = 14)
    }
}
