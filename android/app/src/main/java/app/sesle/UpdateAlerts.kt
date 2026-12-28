package app.sesle

import android.Manifest
import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Environment

private const val UPDATE_ID = 105

/** Run on the main thread after automatic and manual checks. Never schedule a second poll. */
internal class UpdateAlerts(context: Context) {
    private val app = context.applicationContext
    private val state = app.getSharedPreferences("local_alerts", Context.MODE_PRIVATE)
    private val manager get() = app.getSystemService(NotificationManager::class.java)
    val enabled get() = state.getBoolean("appUpdates", true)

    fun set(active: Boolean) {
        state.edit().putBoolean("appUpdates", active).apply()
        refresh()
    }

    fun refresh(check: UpdateCheck = app.updates, compatible: () -> Boolean = app::matchesPublicApk) {
        val update = check.available
        val github = check.source == InstallSource.GITHUB
        if (!enabled || update == null || !LocalAlerts(app).permitted ||
            (github && (update.apkUrl == null || !compatible()))) {
            manager.cancel(UPDATE_ID)
            return
        }
        if (check.failed(Feed.APP) || state.getString("announcedUpdate", null) == update.id) return
        val click = if (github) {
            // The immutable explicit broadcast only starts a system download. It never launches an activity.
            val action = Intent(app, ApkDownloadReceiver::class.java).setData(Uri.parse(update.apkUrl))
            PendingIntent.getBroadcast(app, UPDATE_ID, action, PendingIntent.FLAG_IMMUTABLE)
        } else {
            val action = Intent(Intent.ACTION_VIEW, Uri.parse(update.url)).setPackage("com.android.vending")
            PendingIntent.getActivity(app, UPDATE_ID, action, PendingIntent.FLAG_IMMUTABLE)
        }
        manager.createNotificationChannel(NotificationChannel(LOCAL_ALERT_CHANNEL, app.getString(R.string.alerts),
            NotificationManager.IMPORTANCE_LOW))
        val title = app.getString(R.string.alert_releases_title) + (update.version?.let { " · $it" } ?: "")
        val body = app.getString(if (github) R.string.alert_releases_download else R.string.alert_releases_play)
        val notification = Notification.Builder(app, LOCAL_ALERT_CHANNEL)
            .setContentTitle(title).setContentText(body).setSmallIcon(R.drawable.bell)
            .setContentIntent(click).setAutoCancel(true).setStyle(Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PUBLIC).build()
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            manager.notify(UPDATE_ID, notification)
            state.edit().putString("announcedUpdate", update.id).apply()
        }
    }
}

/** Reject a stale tap after the release, installed version or installation source changes. */
class ApkDownloadReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        handle(context, intent, context.updates, context::matchesPublicApk)
    }

    internal fun handle(context: Context, intent: Intent, check: UpdateCheck, compatible: () -> Boolean) {
        val url = check.available?.apkUrl ?: return
        if (intent.dataString == url && compatible() && UpdateAlerts(context).enabled) context.downloadApk(url)
    }
}

internal fun Context.downloadApk(url: String) {
    val uri = Uri.parse(url)
    val name = requireNotNull(uri.lastPathSegment)
    runCatching {
        val request = DownloadManager.Request(uri)
            .setTitle(name)
            .setMimeType("application/vnd.android.package-archive")
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        check(getSystemService(DownloadManager::class.java).enqueue(request) > 0)
    }
        .onSuccess { toast(getString(R.string.update_started)) }
        .onFailure { toast(getString(R.string.update_retry)) }
}
