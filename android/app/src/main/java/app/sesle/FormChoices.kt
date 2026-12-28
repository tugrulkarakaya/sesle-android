package app.sesle

import android.content.Context
import android.graphics.Rect
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView

/** One expanded selector per key form. The form and its unsaved fields stay in the same window. */
internal class FormChoices(private val context: Context) {
    private var closeCurrent: (() -> Unit)? = null

    fun collapse(): Boolean {
        val close = closeCurrent ?: return false
        closeCurrent = null
        close()
        return true
    }

    fun <T> control(
        initial: T, values: List<T>, description: String, name: (T) -> String,
        detail: (T) -> String, update: (T) -> Unit
    ): LinearLayout = with(context) {
        var selected = initial
        val group = column().apply { pad(1) }
        val caption = label(description, 13, dim, true)
        val value = label(name(initial), 16, ink, true)
        val arrow = icon(R.drawable.down, green).apply { pad(6) }
        val header = row().apply {
            minimumHeight = dp(50)
            pad(14, 10)
            put(column().apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                put(caption)
                put(value, top = 3)
            }, 0, weight = 1f)
            put(arrow, 30, 30, left = 8)
        }
        val list = column().apply { pad(6, 5) }
        group.put(header)
        group.put(list)

        fun showHeader(open: Boolean) {
            group.background = shape(white, 16, if (open) green else rule)
            header.contentDescription = "$description. ${name(selected)}"
            header.stateDescription = getString(if (open) R.string.choice_expanded else R.string.choice_collapsed)
            caption.setTextColor(if (open) green else dim)
            arrow.rotation = if (open) 180f else 0f
            arrow.background = shape(if (open) mint else paper, 15)
            // The selected value appears only once, in the radio list while open.
            value.text = if (open) "" else name(selected)
            value.visibility = if (open) View.GONE else View.VISIBLE
            list.visibility = if (open) View.VISIBLE else View.GONE
            if (!open) list.removeAllViews()
        }

        fun expand() {
            (header.rootView.findFocus() as? EditText)?.clearFocus()
            header.windowInsetsController?.hide(WindowInsets.Type.ime())
            closeCurrent = { showHeader(false) }
            showHeader(true)
            for (item in values) {
                list.put(choiceRow(name(item), detail(item), item == selected) {
                    selected = item
                    collapse()
                    update(item)
                })
            }
            group.revealChoices()
        }

        showHeader(false)
        header.press(16) {
            val wasOpen = list.visibility == View.VISIBLE
            collapse()
            if (!wasOpen) expand()
        }
        group
    }
}

private fun Context.choiceRow(title: String, hint: String, selected: Boolean, choose: () -> Unit) =
    row().apply {
        minimumHeight = dp(56)
        pad(10, 11)
        if (selected) background = shape(mint, 12)
        val mark = if (selected) icon(R.drawable.check, white).apply {
            background = shape(green, 11)
            pad(3)
        } else View(context).apply { background = shape(white, 11, muted) }
        put(mark, 21, 21)
        put(column().apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            put(label(title, 16, ink, selected))
            put(prose(hint, if (selected) green else dim, 14), top = 3)
        }, 0, weight = 1f, left = 12)
        contentDescription = "$title. $hint"
        isSelected = selected
        press(12, choose)
    }

/** Keep the heading reachable when the editor list is taller than the available screen. */
private fun View.revealChoices() {
    addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
        override fun onLayoutChange(view: View, l: Int, t: Int, r: Int, b: Int,
                                    oldL: Int, oldT: Int, oldR: Int, oldB: Int) {
            removeOnLayoutChangeListener(this)
            val viewport = rootView.findViewWithTag<ScrollView>("sesle-sheet-scroll") ?: return
            requestRectangleOnScreen(Rect(0, 0, width, minOf(height, viewport.height)), true)
        }
    })
}
