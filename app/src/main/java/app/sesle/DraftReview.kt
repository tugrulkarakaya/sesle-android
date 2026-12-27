package app.sesle

import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.LinearLayout
import app.sesle.speech.Draft
import app.sesle.speech.DraftPair
import java.util.Locale

/** No transcript, view or activity reference is retained. Only the current version is sent for revisions. */
internal class WritingDraft(context: Context, pair: DraftPair, previous: WritingDraft? = null) {
    private val route = Preferences(context).writingRoute
    var pair = pair
        private set
    private var prior = previous?.pair
    private var priorIndex = previous?.index ?: 0
    val canUndo get() = prior != null
    var index = if (pair.second != null && previous?.selected?.language == pair.second?.language) 1 else 0
        private set
    val selected: Draft get() = if (index == 1) requireNotNull(pair.second) else pair.first
    fun valid(context: Context) = Preferences(context).run { hasKey && route == writingRoute }
    fun select(index: Int) { this.index = if (index == 1 && pair.second != null) 1 else 0 }
    fun undo() {
        pair = prior ?: return
        prior = null
        select(priorIndex)
    }

    fun both(): String = pair.second?.let { pair.first.text + "\n\n" + it.text } ?: pair.first.text
}

private fun Context.languageName(tag: String): String {
    val display = resources.configuration.locales[0]
    return Locale.forLanguageTag(tag).getDisplayName(display).ifBlank { tag }
        .replaceFirstChar { it.titlecase(display) }
}

/** Keep each action legible even with large fonts, a narrow overlay or long translations. */
private fun Context.reviewActions(primary: LinearLayout, revise: View): LinearLayout =
    object : LinearLayout(this) {
        init {
            put(primary, 0, weight = 2f)
            put(revise, 0, weight = 1.16f, left = 7)
        }

        private fun wraps(view: View): Boolean = when (view) {
            is TextView -> view.lineCount > 1
            is ViewGroup -> (0 until view.childCount).any { wraps(view.getChildAt(it)) }
            else -> false
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            fun arrange(stacked: Boolean) {
                orientation = if (stacked) VERTICAL else HORIZONTAL
                for (i in 0..1) {
                    val params = getChildAt(i).layoutParams as LayoutParams
                    params.width = if (stacked) FILL else 0
                    params.weight = if (stacked) 0f else if (i == 1) 1.16f else 2f
                    params.marginStart = if (i == 1 && !stacked) context.dp(7) else 0
                    params.topMargin = if (i == 1 && stacked) context.dp(7) else 0
                }
            }
            arrange(false)
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            if (wraps(this)) {
                arrange(true)
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
    }

/** The same language selection controls copy, insert and save on every surface. */
internal fun Context.draftReview(
    draft: WritingDraft,
    onRevise: () -> Unit,
    onClose: () -> Unit,
    onInsert: ((String) -> Unit)? = null,
    onSave: ((String) -> Unit)? = null,
    overlay: Boolean = false,
    inSheet: Boolean = false
): LinearLayout {
    val card = column().apply {
        if (!inSheet) {
            background = shape(white, 24, rule)
            pad(if (overlay) 12 else 14, if (overlay) 8 else 12)
        }
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
    fun render(): Unit = with(card) {
        removeAllViews()
        val pair = draft.pair
        val second = pair.second
        val selected = draft.selected
        val language = languageName(selected.language)
        val title = getString(R.string.compose_title)
        val hasHeading = !inSheet || draft.canUndo || second == null
        val report = contentReportMenu(ReportSource.DRAFT, selected.text)
        if (hasHeading) put(row().apply {
            put(icon(R.drawable.spark, green), 20, 20)
            put(label(when {
                second != null -> title
                inSheet -> language
                else -> "$title · $language"
            }, 17, ink, true).apply { isAccessibilityHeading = true }, 0, weight = 1f, left = 8)
            if (draft.canUndo) put(tool(R.drawable.redo, getString(R.string.compose_undo)) {
                draft.undo()
                render()
            }.apply { scaleX = -1f }, 48, 48)
            if (report != null) put(report, 48, 48)
            if (!inSheet) put(tool(R.drawable.close, getString(R.string.sheet_close), onTap = onClose), 48, 48)
        })
        if (second != null) {
            put(tabs(languageName(pair.first.language), languageName(second.language), draft.index == 1) {
                draft.select(if (it) 1 else 0)
                render()
            })
        }
        val copy = getString(R.string.home_copy)
        fun copyButton(both: Boolean): View {
            val text = if (both) getString(R.string.compose_copy_both) else copy
            val description = if (both) text else "$copy · $language"
            val face = label(text, if (both) 14 else 15, if (both) green else ink, true)
            val glyph = icon(R.drawable.copy, if (both) green else ink)
            val button = row().apply {
                background = if (both) null else shape(if (onInsert == null) coral else mint, 16)
                gravity = Gravity.CENTER
                minimumHeight = dp(48)
                pad(5, 6)
                contentDescription = description
                put(glyph, 18, 18)
                put(face, WRAP, left = 6)
            }
            fun status(copied: Boolean) {
                face.text = if (copied) getString(R.string.home_copied) else text
                glyph.setImageResource(if (copied) R.drawable.check else R.drawable.copy)
                button.contentDescription = if (copied) face.text else description
            }
            val reset = Runnable { status(false) }
            button.press {
                if (!button.isAttachedToWindow || !draft.valid(context)) return@press
                runCatching { copyPrivate(if (both) draft.both() else selected.text) }
                    .onSuccess {
                        status(true)
                        button.removeCallbacks(reset)
                        button.postDelayed(reset, 1600)
                    }.onFailure { toast(getString(R.string.home_copy_failed)) }
            }
            return button
        }
        val primary = row().apply {
            if (onInsert != null) {
                put(action(getString(R.string.compose_insert)) { onInsert(selected.text) }.apply {
                    background = shape(coral, 16)
                    setTextColor(ink)
                    pad(6, 8)
                    minimumHeight = dp(48)
                }, 0, weight = 1f)
            }
            put(copyButton(false), 0, weight = 1f, left = if (onInsert == null) 0 else 7)
            if (onSave != null) put(tool(R.drawable.note, getString(R.string.journal_save_as_note)) {
                onSave(selected.text)
            }.apply { background = shape(mint, 16) }, 48, 48, left = 7)
        }
        val revise = row().apply {
            val title = getString(R.string.compose_revise)
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            pad(5, 7)
            background = shape(ink, 16)
            put(icon(R.drawable.mic, coral), 19, 19)
            put(label(title, 14, white, true), WRAP, left = 4)
            contentDescription = title
            press { if (draft.valid(context)) onRevise() else toast(getString(R.string.compose_route_changed)) }
        }
        put(reviewActions(primary, revise), top = 8)
        put(prose(selected.text, ink, if (overlay) 16 else 18).apply {
            isSaveEnabled = false
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            if (!overlay) setTextIsSelectable(true)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            pad(3, 6)
        }, top = 5)
        if (second != null) {
            if (!hasHeading && report != null) put(row().apply {
                put(copyButton(true), 0, weight = 1f)
                put(report, 48, 48)
            }) else put(copyButton(true))
            put(prose(getString(R.string.compose_both), dim, 13), top = 3)
        }
        if (overlay || inSheet) put(prose(context.composeNotice(Preferences(context)), dim, 13), top = 7)
    }
    render()
    return card
}
