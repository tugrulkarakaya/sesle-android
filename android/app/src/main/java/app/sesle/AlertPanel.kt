package app.sesle

import android.Manifest
import android.content.Intent
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView

internal const val ALERT_PERMISSION = 42
internal const val FIRST_ALERT_PERMISSION = 43

/** Only the visible host activity can initiate the one-time system request. */
internal fun MainActivity.offerNotifications(alerts: LocalAlerts) {
    if (alerts.asked || alerts.offered || alerts.permitted || isFinishing ||
        Alert.entries.any { alerts.enabled(it) } || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) return
    alerts.requested()
    alerts.answered()
    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), FIRST_ALERT_PERMISSION)
}

internal fun MainActivity.chooseAlert(alert: Alert, active: Boolean, done: () -> Unit) {
    chooseNotification(active, { LocalAlerts(this).set(alert, it) }, done)
}

private fun MainActivity.chooseNotification(active: Boolean, save: (Boolean) -> Unit, done: () -> Unit) {
    val alerts = LocalAlerts(this)
    if (active && !alerts.permitted) {
        if (alerts.asked && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            onAlertSettingsReturn = {
                if (alerts.permitted) save(true)
                done()
            }
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            return
        }
        alerts.requested()
        onAlertPermission = {
            if (alerts.permitted) save(true) else toast(getString(R.string.alert_blocked))
            done()
        }
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ALERT_PERMISSION)
    } else {
        save(active)
        done()
    }
}

internal fun Panels.setupReminder(): TextView {
    val alerts = LocalAlerts(home)
    fun title() = getString(if (alerts.enabled(Alert.SETUP)) R.string.alert_cancel else R.string.alert_setup)
    lateinit var button: TextView
    button = action(title(), true) {
        home.chooseAlert(Alert.SETUP, !alerts.enabled(Alert.SETUP)) { button.text = title() }
    }
    return button
}

internal fun Panels.alertPanel(): Unit {
    val alerts = LocalAlerts(home)
    alerts.answered()
    panel(getString(R.string.alerts)) { dialog ->
        explain(getString(R.string.alert_local))
        fun toggle(alert: Alert, title: Int, detail: Int) {
            put(switchRow(getString(title), alerts.enabled(alert)) { value ->
                home.chooseAlert(alert, value) { if (current(dialog)) alertPanel() }
            }, top = 15)
            put(prose(getString(detail), dim, 14), top = 6)
        }
        val releases = UpdateAlerts(home)
        put(switchRow(getString(R.string.alert_releases), releases.enabled && alerts.permitted) { value ->
            home.chooseNotification(value, releases::set) { if (current(dialog)) alertPanel() }
        }, top = 15)
        put(prose(getString(R.string.alert_releases_hint), dim, 14), top = 6)
        toggle(Alert.WEEK, R.string.alert_week, R.string.alert_week_body)
        if (!alerts.tipDone) toggle(Alert.TIP, R.string.alert_tip, R.string.alert_tip_body)
        if (!prefs.hasKey) {
            put(label(getString(R.string.alert_setup_title), 16, ink, true), top = 18)
            put(prose(getString(R.string.alert_setup_body), dim, 14), top = 6)
            put(setupReminder(), top = 10)
        }
        if (alerts.asked && !alerts.permitted) {
            put(prose(getString(R.string.alert_blocked), rust, 14), top = 14)
            put(action(getString(R.string.alert_open), true) {
                home.onAlertSettingsReturn = { if (current(dialog)) alertPanel() }
                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
            }, top = 10)
        }
        put(action(getString(R.string.personal_done)) { close() }, top = 18)
    }
}

/** Inline only. A successful bubble or note dictation can also qualify on the next visit. */
internal fun MainActivity.weeklyOffer(parent: LinearLayout) {
    val alerts = LocalAlerts(this)
    if (alerts.offered) return
    val slot = column()
    parent.put(slot)
    Journal(this).submit({ it }) { result ->
        val state = result.getOrNull() ?: return@submit
        if (isDestroyed || !slot.isAttachedToWindow || !state.countEnabled || state.dictations == 0 ||
            alerts.offered) return@submit
        slot.put(column().apply {
            pad(14)
            background = shape(mint, 18)
            put(prose(getString(R.string.alert_offer), ink))
            put(action(getString(R.string.alert_choose)) {
                slot.removeAllViews()
                dialogs.alertPanel()
            }, top = 10)
            put(action(getString(R.string.alert_skip), true) {
                alerts.answered()
                slot.removeAllViews()
            }, top = 6)
        }, top = 12)
    }
}
