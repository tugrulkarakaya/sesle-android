package app.sesle

import android.content.Context
import android.widget.LinearLayout
import app.sesle.telemetry.Destination
import app.sesle.telemetry.Telemetry

internal class Diagnostics(context: Context) {
    private val state = context.getSharedPreferences("diagnostics", Context.MODE_PRIVATE)
    val telemetry = Telemetry(BuildConfig.POSTHOG_TOKEN, BuildConfig.POSTHOG_REGION, BuildConfig.SENTRY_DSN) {
        state.getBoolean("shown_$it", false) && selected(it)
    }
    val needsNotice get() = telemetry.available.any { !state.getBoolean("shown_$it", false) }
    fun selected(destination: Destination) = state.getBoolean(destination.name, true)
    fun set(destination: Destination, enabled: Boolean) = state.edit().putBoolean(destination.name, enabled).apply()
    fun shown() {
        val change = state.edit()
        telemetry.available.forEach { change.putBoolean("shown_$it", true) }
        change.apply()
    }
}

internal val Context.diagnostics get() = (applicationContext as SesleApp).diagnostics

internal fun Panels.diagnosticsNotice() {
    if (!diagnostics.needsNotice) return
    diagnosticsPanel()
    diagnostics.shown()
}

internal fun Panels.diagnosticsPanel() {
    panel(getString(R.string.diagnostics)) {
        diagnosticOptions()
        put(action(getString(R.string.personal_done)) { close() }, top = 16)
        put(action(getString(R.string.disable_all), true) {
            diagnostics.telemetry.available.forEach { diagnostics.set(it, false) }
            close()
        }, top = 8)
    }
}

private fun LinearLayout.diagnosticOptions() = with(context) {
    if (diagnostics.telemetry.available.isEmpty()) return@with
    put(prose(getString(R.string.diagnostics_body)), top = 14)
    diagnostics.telemetry.available.forEach { service ->
        val label = when (service) {
            Destination.POSTHOG -> R.string.usage_service
            Destination.SENTRY -> R.string.performance_service
        }
        put(switchRow(getString(label), diagnostics.selected(service)) {
            diagnostics.set(service, it)
        }, top = 8)
    }
}
