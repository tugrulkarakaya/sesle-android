package app.sesle

import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.widget.*
import app.sesle.speech.Style
import java.text.NumberFormat

internal fun Style.title(context: Context) = context.getString(when (this) {
    Style.FORMAL -> R.string.personal_formal
    Style.CASUAL -> R.string.personal_casual
    Style.VERY_CASUAL -> R.string.personal_very_casual
    Style.EXCITED -> R.string.personal_excited
})

internal fun Style.subtitle(context: Context) = context.getString(when (this) {
    Style.FORMAL -> R.string.personal_formal_hint
    Style.CASUAL -> R.string.personal_casual_hint
    Style.VERY_CASUAL -> R.string.personal_very_casual_hint
    Style.EXCITED -> R.string.personal_excited_hint
})

internal fun Style.example(context: Context) = context.getString(when (this) {
    Style.FORMAL -> R.string.personal_formal_example
    Style.CASUAL -> R.string.personal_casual_example
    Style.VERY_CASUAL -> R.string.personal_very_casual_example
    Style.EXCITED -> R.string.personal_excited_example
})

internal fun Context.switchRow(name: String, initial: Boolean, change: (Boolean) -> Unit) =
    Switch(this).apply {
        text = name
        isChecked = initial
        textSize = 15f
        switchPadding = dp(8)
        setTextColor(ink)
        minimumHeight = dp(54)
        background = shape(white, 16)
        pad(13, 10)
        val states = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        trackTintList = ColorStateList(states, intArrayOf(0xFF9DD9C2.toInt(), rule))
        thumbTintList = ColorStateList(states, intArrayOf(green, muted))
        setOnCheckedChangeListener { _, value -> change(value) }
    }

private fun Context.badges(group: Group): View = row().apply {
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    val tones = listOf(0xFF1A795D,0xFF276BA0,0xFF45598F,0xFF974777)
    group.examples.forEachIndexed { i, example ->
        val drawable = runCatching { packageManager.getApplicationIcon(group.packages[i]) }.getOrNull()
        val badge = if (drawable != null) ImageView(context).apply {
            setImageDrawable(drawable)
        } else label(example.take(1), 12, white, true).apply {
            gravity = Gravity.CENTER
            background = shape(tones[(i + group.ordinal) % 4].toInt(), 14)
        }
        put(badge, 26, 26, left = if (i > 0) 4 else 0)
    }
}

internal fun Panels.styles(back: () -> Unit = ::close): Unit = panel(getString(R.string.personal_styles), back) {
    if (!prefs.cleanup) {
        explain(getString(R.string.personal_style_off))
        put(action(getString(R.string.personal_enable)) {
            prefs.cleanup = true
            home.drawPage()
            styles(back)
        }, top = 12)
    } else {
        explain(getString(R.string.personal_style_help))
    }
    Group.entries.forEach { group ->
        val selected = prefs.style(group)
        put(column().apply {
            pad(14, 13)
            background = shape(white, 19, rule)
            put(row().apply {
                put(label(group.title(home), 17, ink, true), 0, weight = 1f)
                put(label(selected.title(home), 13, green, true).apply {
                    background = shape(mint, 16)
                    pad(9, 5)
                }, WRAP)
                put(icon(R.drawable.right, dim), 18, 18, left = 4)
            })
            put(badges(group), top = 10)
            put(prose(group.examples.joinToString(" · "), dim, 13), top = 6)
            contentDescription = "${group.title(home)}. ${selected.title(home)}. ${group.examples.joinToString()}"
            press { chooseStyle(group) { styles(back) } }
        }, top = 10)
    }
    put(prose(getString(R.string.personal_group_help), dim, 13), top = 14)
}

private fun Panels.chooseStyle(group: Group, back: () -> Unit): Unit = panel(group.title(home), back) {
    put(badges(group), top = 14)
    explain(getString(
        if (group == Group.OTHER) R.string.personal_group_others else R.string.personal_group_examples,
        group.examples.joinToString(", ")
    ))
    Style.choices(group).forEach { style ->
        val selected = prefs.style(group) == style
        put(column().apply {
            background = if (selected) shape(mint, 20, green) else shape(white, 20, rule)
            pad(15)
            put(row().apply {
                put(label(style.title(home), 17, ink, true), 0, weight = 1f)
                if (selected) put(icon(R.drawable.check, green), 21, 21)
            })
            put(prose(style.subtitle(home), dim, 14), top = 4)
            put(label(style.example(home), 17, ink).apply { setLineSpacing(0f, 1.2f) }, top = 12)
            contentDescription = "${style.title(home)}. ${style.subtitle(home)}. ${style.example(home)}"
            isSelected = selected
            press {
                prefs.setStyle(group, style)
                home.drawPage()
                back()
            }
        }, top = 12)
    }
}

internal fun Panels.appearance(back: () -> Unit = ::close): Unit = panel(getString(R.string.personal_appearance), back) {
    var size = prefs.bubbleSize
    var opacity = prefs.opacity
    var shrink = prefs.shrink
    var dot = prefs.shrinkToDot
    var search = prefs.shrinkSearch
    val demo = row().apply {
        pad(5, 10)
        background = shape(0xFFE1F0E9.toInt(), 22)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }
    put(demo, top = 14)
    val sizes = row()
    val names = listOf(R.string.personal_small, R.string.personal_medium,
        R.string.personal_large, R.string.personal_extra_large).map { getString(it) }
    val percentFormat = NumberFormat.getPercentInstance(resources.configuration.locales[0])
    val sizeLabel = label("", 16, ink, true)
    val percent = label("", 16, ink, true)
    fun update() {
        sizeLabel.text = getString(R.string.personal_size, names[size])
        percent.text = getString(R.string.personal_opacity, percentFormat.format(opacity / 100.0))
        demo.removeAllViews()
        fun show(compact: Boolean) {
            demo.put(column().apply {
                gravity = Gravity.CENTER
                val bubble = OverlayBar(context, false).apply {
                    idle(size, opacity, compact, dot) {}.apply { isClickable = false; isFocusable = false }
                }
                put(bubble, WRAP)
                put(label(if (compact) getString(R.string.personal_compact) else getString(R.string.personal_normal), 13, dim, true).apply { gravity = Gravity.CENTER })
            }, 0, weight = 1f)
        }
        show(false)
        if (shrink) {
            demo.put(icon(R.drawable.arrow, dim), 18, 18)
            show(true)
        }
        for (i in 0 until sizes.childCount) {
            val v = sizes.getChildAt(i) as TextView
            v.isSelected = i == size
            v.background = if (i == size) shape(ink, 16) else shape(white, 16, rule)
            v.setTextColor(if (i == size) white else ink)
        }
    }
    put(sizeLabel, top = 18)
    names.forEachIndexed { index, name ->
        sizes.put(label((index+1).toString(), 16, ink, true).apply {
            gravity = Gravity.CENTER
            contentDescription = name
            press { size = index; update() }
        }, 0, 48, weight = 1f, left = if (index == 0) 0 else 6)
    }
    put(sizes, top = 10)
    put(percent, top = 16)
    put(SeekBar(home).apply {
        min = 30
        max = 100
        progress = opacity
        contentDescription = getString(R.string.personal_slider)
        stateDescription = percentFormat.format(opacity / 100.0)
        progressTintList = ColorStateList.valueOf(green)
        thumbTintList = ColorStateList.valueOf(green)
        setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(bar: SeekBar, p: Int, fromUser: Boolean) {
                opacity = p
                stateDescription = percentFormat.format(p / 100.0)
                update()
            }
            override fun onStartTrackingTouch(bar: SeekBar) {}
            override fun onStopTrackingTouch(bar: SeekBar) {}
        })
    }, FILL, 48)
    val options = column().apply {
        put(switchRow(getString(R.string.personal_dot), dot) { dot = it; update() }, top = 5)
        put(switchRow(getString(R.string.personal_search), search) { search = it }, top = 5)
        visibility = if (shrink) View.VISIBLE else View.GONE
    }
    put(switchRow(getString(R.string.personal_shrink), shrink) {
        shrink = it
        options.visibility = if (it) View.VISIBLE else View.GONE
        update()
    })
    put(options, left = 14)
    put(prose(getString(R.string.personal_shrink_help), dim, 13), top = 10)
    put(action(getString(R.string.personal_save)) {
        prefs.bubbleSize = size
        prefs.opacity = opacity
        prefs.shrink = shrink
        prefs.shrinkToDot = dot
        prefs.shrinkSearch = search
        back()
        toast(getString(R.string.personal_saved))
    }, top = 15)
    update()
}

internal fun Panels.demo(back: () -> Unit = ::close) = panel(getString(R.string.personal_demo), back) {
    explain(getString(R.string.personal_demo_help))
    val message = prose(getString(R.string.personal_field), dim, 17).apply {
        minimumHeight = dp(72)
        background = shape(white, 15, rule)
        pad(15)
        accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
    }
    val guide = prose("", white, 17).apply { gravity = Gravity.CENTER }
    val stage = column().apply {
        pad(14, 15)
        gravity = Gravity.CENTER_HORIZONTAL
        background = forest()
        put(guide)
    }
    val wave = Wave(home)
    val button = icon(R.drawable.mic, ink).apply { pad(22); background = speechButton(); touchFeedback() }
    stage.put(FrameLayout(home).apply {
        addView(wave, FrameLayout.LayoutParams(FILL, FILL))
        addView(button, FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER))
    }, FILL, 126, top = 6)
    val hint = prose("", light, 14).apply { gravity = Gravity.CENTER }
    stage.put(hint)
    put(stage, top = 16)
    put(message, top = 12)
    var step = 0
    fun render() {
        button.setImageResource(listOf(R.drawable.mic, R.drawable.stop, R.drawable.redo)[step])
        button.contentDescription = getString(when (step) {
            0 -> R.string.personal_start
            1 -> R.string.personal_stop
            else -> R.string.personal_retry
        })
        guide.text = when (step) {
            0 -> getString(R.string.personal_tap_mic)
            1 -> getString(R.string.personal_preview, Style.VERY_CASUAL.example(home))
            else -> getString(R.string.personal_ready)
        }
        hint.text = getString(when (step) {
            0 -> R.string.personal_no_recording
            1 -> R.string.personal_tap_stop
            else -> R.string.personal_tap_retry
        })
        wave.amplitude = .73f
        wave.phase = if (step == 1) Phase.RECORDING else Phase.IDLE
        message.text = if (step == 2) {
            (if (prefs.cleanup) prefs.style(Group.OTHER) else Style.VERY_CASUAL).example(home)
        } else getString(R.string.personal_field)
        message.setTextColor(if (step == 2) ink else muted)
    }
    render()
    button.press(45) { step = (step + 1) % 3; render() }
    put(action(getString(R.string.personal_done), onTap = back), top = 15)
}
