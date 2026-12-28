package app.sesle

import android.content.Context
import android.view.View
import android.view.inputmethod.EditorInfo
import app.sesle.speech.RouterRoute

internal val RouterRoute.label get() = when (this) {
    RouterRoute.AUTO -> R.string.home_auto
    RouterRoute.CHEAPEST -> R.string.router_cost
    RouterRoute.FASTEST -> R.string.router_speed
}

private data class EditorOption(val id: String?, val title: String?, val detail: Int)

private val editorDefaults = listOf(
    EditorOption("openai/gpt-oss-20b", "GPT-OSS 20B + 120B", R.string.router_oss),
    EditorOption("openai/gpt-6-luna", "GPT-6 Luna", R.string.router_luna),
    EditorOption(OSS_LARGE, "GPT-OSS 120B", R.string.router_large),
    EditorOption(ROUTER_HAIKU, "Claude Haiku 5.5", R.string.writer_cost_only),
    EditorOption(ROUTER_SONNET, "Claude Sonnet 5.6", R.string.writer_cost_only),
)

/** Keep unsaved options in the dialog. Switching a row never persists a partial connection. */
internal class RouterControls(context: Context, initial: RouterOptions, choices: FormChoices) {
    var onChange: () -> Unit = {}
    private var route = initial.route
    private val editors = (UpdateCatalog.active?.writers?.keys?.map { id ->
        val preset = editorDefaults.firstOrNull { it.id == id }
        EditorOption(id, preset?.title ?: id, preset?.detail ?: R.string.writer_cost_only)
    } ?: editorDefaults) +
        EditorOption(null, null, R.string.router_id_hint)
    private var editor = editors.firstOrNull { it.id == initial.editor } ?: editors.last()
    private val custom = context.providerInput(context.getString(R.string.router_custom), "provider/model", false).apply {
        imeOptions = imeOptions and EditorInfo.IME_MASK_ACTION.inv() or EditorInfo.IME_ACTION_DONE
        if (editor.id == null) setText(initial.editor) else visibility = View.GONE
        addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: android.text.Editable?) = onChange()
        })
    }
    val options get() = RouterOptions(route, editor.id ?: custom.text.toString().trim())

    val view = with(context) {
        column().apply {
            put(choices.control(route, RouterRoute.entries, getString(R.string.router_route), { value ->
                getString(value.label)
            }, { value ->
                getString(when (value) {
                    RouterRoute.AUTO -> R.string.router_auto_hint
                    RouterRoute.CHEAPEST -> R.string.router_cost_hint
                    RouterRoute.FASTEST -> R.string.router_speed_hint
                })
            }) {
                route = it
                onChange()
            })
            put(choices.control(editor, editors, getString(R.string.writer_default_label),
                { it.title ?: getString(R.string.router_custom) }, { getString(it.detail) }) {
                editor = it
                custom.visibility = if (it.id == null) View.VISIBLE else View.GONE
                if (it.id == null) custom.requestFocus()
                onChange()
            }, top = 8)
            put(custom, top = 8)
        }
    }
}
