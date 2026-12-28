package app.sesle

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Currency
import kotlin.math.roundToInt

private fun Context.snapshotDate() = LocalDate.of(2026, 12, 26).format(
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(resources.configuration.locales[0])
)

internal fun Context.costBasis() = getString(R.string.cost_basis, snapshotDate())

internal fun Context.price(cost: MonthlyCost): String {
    val dollars = NumberFormat.getCurrencyInstance(resources.configuration.locales[0]).apply {
        currency = Currency.getInstance("USD")
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    val low = dollars.format(cost.low)
    val high = dollars.format(cost.high)
    val range = if (high == low) low else "$low – $high"
    return if (cost.unknown) getString(R.string.cost_partial, range) else range
}

internal fun Context.monthly(plan: ModelPlan, editing: Boolean): String {
    val cost = plan.cost(editing)
    return if (cost.unknown) getString(R.string.cost_unknown)
    else getString(R.string.cost_short, price(cost))
}

internal fun Context.visitGuide(page: String) =
    openBrowserLink("https://github.com/tugrulkarakaya/sesle-android/blob/main/docs/$page.md")

internal fun Context.openBrowserLink(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { toast(url) }
}

/** Inline expansion keeps an unsaved key inside its original protected dialog. */
internal fun Context.estimateCard(plan: ModelPlan, editing: Boolean, preview: Boolean = false) = column().apply {
    val cost = plan.cost(editing)
    val value = price(cost)
    val heading = getString(R.string.cost_month)
    val basis = costBasis()
    val accent = if (preview) green else light
    val textColor = if (preview) ink else white
    background = if (preview) shape(mint, 18) else forest()
    val info = column().apply {
        background = shape(white, 16)
        pad(14)
        put(label(getString(R.string.cost_explain), 16, ink, true))
        put(prose(getString(R.string.cost_profile), ink, 14), top = 8)
        if (!editing) put(prose(getString(R.string.cost_edit_off), green, 14), top = 6)
        put(prose(getString(R.string.cost_tokens), dim, 14), top = 8)
        if (cost.cloudflareDaily > 0) put(prose(getString(R.string.cost_cf,
            cost.cloudflareDaily.roundToInt()), green, 14), top = 8)
        if (cost.unknown) put(prose(getString(R.string.cost_incomplete), rust, 14), top = 8)
        put(prose(getString(R.string.cost_limits, snapshotDate()), dim, 14), top = 8)
        UpdateCatalog.active?.let { catalog ->
            put(prose(getString(R.string.update_prices) + " · " + catalog.ratesDate, dim, 14), top = 6)
        }
        put(action(getString(R.string.cost_source), true) { visitGuide("models") }, top = 10)
        visibility = android.view.View.GONE
    }
    val arrow = icon(R.drawable.down, textColor).apply {
        background = shape(if (preview) white else 0x24FFFFFF, 20)
        pad(8)
    }
    val line = row().apply {
        pad(16, if (preview) 12 else 16)
        put(column().apply {
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            put(label(heading, 14, accent, true))
            put(label(value, if (preview || value.length > 17) 19 else 26, textColor, true).apply {
                fontFeatureSettings = "tnum"
            }, top = 3)
            put(label(basis, 13, accent), top = 4)
        }, 0, weight = 1f)
        put(arrow, 36, 36, left = 8)
        contentDescription = "$heading. $value. $basis. " + getString(R.string.cost_explain)
        press(18) {
            val open = info.visibility != android.view.View.VISIBLE
            info.visibility = if (open) android.view.View.VISIBLE else android.view.View.GONE
            arrow.rotation = if (open) 180f else 0f
            isSelected = open
        }
    }
    put(line)
    put(info)
}
