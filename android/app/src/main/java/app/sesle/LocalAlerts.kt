package app.sesle

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import java.text.NumberFormat
import java.time.ZoneId

internal enum class Alert(val title: Int) {
    SETUP(R.string.alert_setup_title), WEEK(R.string.alert_week_title), TIP(R.string.alert_tip_title);
    val id get() = ordinal + 100
    val action get() = "app.sesle.alert.$name"
}

private const val DAY = 86_400_000L
internal const val LOCAL_ALERT_CHANNEL = "local_updates"

/** All decisions run on the main thread. Pending intents carry a destination, never user content. */
internal class LocalAlerts(context: Context) {
    private val app = context.applicationContext
    private val state = app.getSharedPreferences("local_alerts", Context.MODE_PRIVATE)
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    private val alarms get() = app.getSystemService(AlarmManager::class.java)
    private val connected get() = Preferences(app).hasKey
    val offered get() = state.getBoolean("answered", false)
    val asked get() = state.getBoolean("asked", false)
    val tipDone get() = state.getBoolean("tipDone", false)
    val permitted get() = app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED && manager.areNotificationsEnabled() &&
        manager.getNotificationChannel(LOCAL_ALERT_CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun answered() { state.edit().putBoolean("answered", true).apply() }
    fun requested() { state.edit().putBoolean("asked", true).apply() }
    fun enabled(alert: Alert) = state.getBoolean(alert.name, false)
    private fun due(alert: Alert) = state.getLong(alert.action, 0)
    private fun alarm(alert: Alert) = PendingIntent.getBroadcast(app, alert.id,
        Intent(app, AlertReceiver::class.java).setAction(alert.action), PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(alert: Alert, time: Long) {
        // No exact alarm privilege or recurring background job.
        try {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, alarm(alert))
        } catch (_: RuntimeException) {
            state.edit().putBoolean(alert.name, false).apply()
            clear(alert)
            app.toast(app.getString(R.string.alert_unavailable))
            return
        }
        state.edit().putLong(alert.action, time).apply()
    }

    private fun clear(alert: Alert) {
        if (due(alert) != 0L) {
            state.edit().remove(alert.action).apply()
            alarms.cancel(alarm(alert))
        }
        manager.cancel(alert.id)
    }

    fun set(alert: Alert, active: Boolean) {
        if (active && (!permitted || (alert == Alert.SETUP && connected) || (alert == Alert.TIP && tipDone))) return
        state.edit().putBoolean(alert.name, active).apply()
        if (!active) clear(alert)
        else if (alert == Alert.SETUP) schedule(alert, System.currentTimeMillis() + DAY)
        else refresh()
    }

    fun composed() {
        state.edit().putBoolean("tipDone", true).apply()
        set(Alert.TIP, false)
    }

    fun connected() {
        set(Alert.SETUP, false)
        if (enabled(Alert.WEEK) || enabled(Alert.TIP)) refresh()
    }

    fun refresh(done: () -> Unit = {}) {
        if (enabled(Alert.SETUP)) {
            val time = due(Alert.SETUP)
            when {
                connected || time <= 0 -> set(Alert.SETUP, false)
                time > System.currentTimeMillis() -> schedule(Alert.SETUP, time)
                else -> {
                    set(Alert.SETUP, false)
                    if (System.currentTimeMillis() - time < DAY) post(Alert.SETUP, app.getString(R.string.alert_setup_body))
                }
            }
        }
        if (!enabled(Alert.WEEK) && !enabled(Alert.TIP)) return done()
        Journal(app).submit({ it }) { result ->
            try { result.onSuccess { update(it) } } finally { done() }
        }
    }

    fun update(data: JournalState, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        if (enabled(Alert.TIP)) {
            val time = due(Alert.TIP)
            when {
                tipDone -> set(Alert.TIP, false)
                !data.countEnabled || data.dictations < 10 || !connected -> clear(Alert.TIP)
                time == 0L -> schedule(Alert.TIP, now + DAY)
                time > now -> schedule(Alert.TIP, time)
                else -> {
                    composed()
                    if (now - time < DAY) post(Alert.TIP, app.getString(R.string.alert_tip_text))
                }
            }
        }
        if (!enabled(Alert.WEEK)) return
        if (!data.countEnabled || data.weeks.isEmpty()) return clear(Alert.WEEK)
        val last = state.getLong("lastWeek", Long.MIN_VALUE)
        val end = Week.ending(now, zone)
        val finished = data.weeks.find { it.end == end.minusWeeks(1) && it.end.toEpochDay() > last }
        if (finished != null && due(Alert.WEEK) > 0 && now - finished.due(zone) in 0..14_400_000L &&
            due(Alert.WEEK) <= now) {
            state.edit().putLong("lastWeek", finished.end.toEpochDay()).apply()
            post(Alert.WEEK, summary(finished, data.weeks))
        }
        val next = data.weeks.find { it.end == end && it.end.toEpochDay() > last }
        if (next != null) schedule(Alert.WEEK, next.due(zone))
        else if (due(Alert.WEEK) != 0L) {
            state.edit().remove(Alert.WEEK.action).apply()
            alarms.cancel(alarm(Alert.WEEK))
        }
    }

    internal fun summary(week: Week, weeks: List<Week>): String {
        val locale = app.resources.configuration.locales[0]
        val duration = String.format(locale, "%d:%02d:%02d", week.seconds / 3600, week.seconds / 60 % 60, week.seconds % 60)
        val text = app.getString(R.string.alert_total).replace("{time}", duration)
            .replace("{words}", NumberFormat.getIntegerInstance(locale).format(week.words))
        val change = week.change(weeks) ?: return text
        return text + "\n" + app.getString(R.string.alert_change) + " " +
            (if (change > 0) "+" else "") + NumberFormat.getPercentInstance(locale).format(change / 100.0)
    }

    private fun post(alert: Alert, body: String) {
        if (!permitted) return
        manager.createNotificationChannel(NotificationChannel(LOCAL_ALERT_CHANNEL, app.getString(R.string.alerts),
            NotificationManager.IMPORTANCE_LOW))
        val intent = Intent(app, MainActivity::class.java).setAction(alert.action)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = Notification.Builder(app, LOCAL_ALERT_CHANNEL)
            .setSmallIcon(R.drawable.bell)
            .setContentTitle(app.getString(alert.title))
            .setContentText(body).setStyle(Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setTimeoutAfter(DAY)
            .setContentIntent(PendingIntent.getActivity(app, alert.id, intent, PendingIntent.FLAG_IMMUTABLE))
            .build()
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            manager.notify(alert.id, notification)
        }
    }
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED -> Unit
            else -> if (Alert.entries.none { it.action == intent.action }) return
        }
        val pending = goAsync()
        LocalAlerts(context).refresh { pending.finish() }
    }
}
