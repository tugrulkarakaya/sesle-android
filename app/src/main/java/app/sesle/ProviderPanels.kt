package app.sesle

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import app.sesle.speech.*

internal val Model.editProvider get() = if (worker) Provider.GROQ.title else provider.title

internal fun Model.notice(context: Context, cleanup: Boolean): String = with(context) {
    val route = when {
        this@notice == Model.LIVE -> getString(R.string.live_notice)
        worker -> getString(R.string.worker_notice, title.substringBefore(" ·"))
        else -> getString(R.string.direct_notice, provider.title)
    }
    if (cleanup) "$route " + getString(R.string.cleanup_notice, editProvider) else route
}

private val Provider.defaultModel get() = when (this) {
    Provider.GROQ -> Model.TURBO
    Provider.GEMINI -> Model.GEMINI_LITE
    Provider.OPENAI -> Model.OPENAI_FULL
    Provider.WORKER -> Model.CF_TURBO
}

private val Provider.introduction get() = when (this) {
    Provider.GROQ -> R.string.guide_groq
    Provider.GEMINI -> R.string.guide_gemini
    Provider.OPENAI -> R.string.guide_openai
    Provider.WORKER -> R.string.guide_worker
}

private val Model.description get() = when (this) {
    Model.TURBO, Model.EDGE_TURBO -> R.string.guide_turbo
    Model.FULL, Model.EDGE_FULL -> R.string.guide_full
    Model.GEMINI_LITE -> R.string.guide_lite
    Model.GEMINI_FLASH -> R.string.guide_flash
    Model.OPENAI_FULL -> R.string.guide_transcribe
    Model.OPENAI_MINI -> R.string.legacy_model
    Model.CF_TURBO -> R.string.guide_cf
    Model.SCRIBE -> R.string.guide_scribe
    Model.LIVE -> R.string.stream_mode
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
                    Provider.WORKER -> R.string.worker_hint
                })
            }
            val recommended = guided && provider == Provider.GROQ && !prefs.hasKey
            put(option(if (provider == Provider.WORKER) R.drawable.settings else R.drawable.waveform,
                provider.title, description, selected, recommended) {
                when {
                    !guided || provider == Provider.WORKER -> chooseModel(provider, here)
                    prefs.connected(provider) -> activate(provider.defaultModel)
                    else -> key(provider.defaultModel, back = here)
                }
            }.apply {
                background = if (selected) shape(mint, 18, green) else shape(white, 18, rule)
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
        val selected = prefs.model == choice && prefs.connected(provider)
        put(option(R.drawable.waveform, choice.title, getString(choice.description), selected) {
            when {
                selected -> close()
                choice.worker -> workerNotice(choice, here)
                prefs.connected(provider) -> activate(choice)
                else -> key(choice, back = here)
            }
        }.apply {
            background = if (selected) shape(mint, 18, green) else shape(white, 18, rule)
            isSelected = selected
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
                connected && active -> choice.title
                connected -> getString(R.string.stored)
                else -> getString(R.string.no_key)
            }
            put(option(R.drawable.key, provider.title, hint, connected) {
                key(choice, activate = active || !prefs.hasKey, back = here, after = here)
            }.apply { background = shape(white, 18, rule) }, top = 10)
        }
        put(prose(getString(R.string.guide_manage), dim, 14), top = 14)
    }

private fun Context.input(title: String, placeholder: String, secret: Boolean) = EditText(this).apply {
    inputType = InputType.TYPE_CLASS_TEXT or if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_VARIATION_URI
    isSingleLine = true
    isSaveEnabled = false
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO
    imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI or
        if (secret) EditorInfo.IME_ACTION_DONE else EditorInfo.IME_ACTION_NEXT
    setTextColor(ink)
    setHintTextColor(muted)
    contentDescription = title
    textSize = 16f
    minimumHeight = dp(52)
    background = shape(white, 14, muted)
    pad(14)
    hint = placeholder
}

/** Model changes happen inside the same form so pasted secrets never enter a navigation argument. */
private fun Context.modelControl(initial: Model, update: (Model) -> Unit): LinearLayout = column().apply {
    val description = getString(R.string.guide_change)
    val title = label(initial.title, 15, ink, true)
    val options = column().apply { visibility = View.GONE }
    val button = row().apply {
        pad(14, 12)
        background = shape(white, 16, rule)
        put(column().apply {
            put(title)
            put(label(description, 14, green), top = 4)
        }, 0, weight = 1f)
        put(icon(R.drawable.down, dim), 20, 20, left = 8)
        contentDescription = "${initial.title}. $description"
        press {
            options.visibility = if (options.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }
    put(button)
    for (model in Model.entries.filter { it.provider == initial.provider }) {
        options.put(option(R.drawable.waveform, model.title, getString(model.description)) {
            title.text = model.title
            button.contentDescription = "${model.title}. $description"
            options.visibility = View.GONE
            update(model)
        }.apply { background = shape(mint, 16) }, top = 6)
    }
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
        val modelControl = if (activate && !worker) home.modelControl(choice) { model = it } else null
        val host = home.input(getString(R.string.worker_url), "https://sesle.example.workers.dev", false)
        if (worker) {
            explain(getString(R.string.worker_instructions))
            put(prose(getString(R.string.worker_warning), dim, 14), top = 8)
            host.setText(prefs.workerUrl.orEmpty())
            put(host, top = 14)
        } else {
            val url = requireNotNull(provider.keyUrl)
            put(column().apply {
                pad(14)
                background = shape(mint, 18)
                put(prose(getString(when (provider) {
                    Provider.OPENAI -> R.string.openai_billing
                    Provider.GEMINI -> R.string.gemini_billing
                    else -> R.string.groq_billing
                }), ink, 14))
                put(action(getString(R.string.get_key, provider.title), true) {
                    runCatching { home.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        .onFailure { toast(url) }
                }.apply { background = shape(white, 15) }, top = 10)
            }, top = 12)
        }
        val name = if (worker) "SESLE_TOKEN" else getString(R.string.key_label, provider.title)
        put(label(name, 14, ink, true), top = 16)
        val field = home.input(name, if (worker) "SESLE_TOKEN" else getString(R.string.show_key_hint), true)
        put(field, top = 7)
        val feedback = prose("", rust, 14).apply {
            visibility = View.GONE
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        put(feedback, top = 8)
        if (modelControl != null) put(modelControl, top = 12)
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
            field.isEnabled = !pending
            modelControl?.visibility = if (pending) View.GONE else View.VISIBLE
            save.text = getString(if (pending) R.string.checking else R.string.verify)
        }
        val target = if (worker) "Cloudflare Worker" else provider.title
        put(prose(getString(R.string.verify_help, target) + " " + choice.notice(home, prefs.cleanup), dim, 13), top = 12)
        save = action(getString(R.string.verify)) {
            val key = field.text.toString().trim()
            val url = if (worker) host.text.toString().trim().trimEnd('/') else null
            if (url != null && !validWorker(url)) return@action warn(getString(R.string.need_host))
            if (key.isBlank()) return@action warn(getString(R.string.need_key, provider.title))
            val selected = model
            val session = SpeechSession(selected, url)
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
                        val message = error ?: runCatching { prefs.saveKey(provider, key, url); null }
                            .getOrElse { getString(R.string.store_failed) }
                        if (message == null) {
                            if (activate) prefs.model = selected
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
        if (prefs.connected(choice)) put(action(getString(R.string.remove), true) {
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
