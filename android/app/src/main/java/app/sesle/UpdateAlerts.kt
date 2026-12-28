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
import kotlin.concurrent.thread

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
        val title = app.getString(R.string.alert_releases_title) + (update.version?.let { " · $it" } ?: "")
        val body = app.getString(if (github) R.string.alert_releases_download else R.string.alert_releases_play)
        if (post(title, body, click)) state.edit().putString("announcedUpdate", update.id).apply()
    }

    private fun post(title: String, body: String, click: PendingIntent): Boolean {
        manager.createNotificationChannel(NotificationChannel(LOCAL_ALERT_CHANNEL, app.getString(R.string.alerts),
            NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(app, LOCAL_ALERT_CHANNEL)
            .setContentTitle(title).setContentText(body).setSmallIcon(R.drawable.bell)
            .setContentIntent(click).setAutoCancel(true).setStyle(Notification.BigTextStyle().bigText(body))
            .setVisibility(Notification.VISIBILITY_PUBLIC).build()
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            manager.notify(UPDATE_ID, notification)
            return true
        }
        return false
    }

    fun track(id: Long, url: String) {
        state.edit().putLong("apkDownloadId", id).putString("apkDownloadUrl", url).apply()
    }

    fun tracking(id: Long) = id >= 0 && state.getLong("apkDownloadId", -1) == id

    fun finishDownload(id: Long, status: Int, check: UpdateCheck = app.updates) {
        if (!tracking(id) || (status != DownloadManager.STATUS_SUCCESSFUL && status != DownloadManager.STATUS_FAILED)) return
        val url = state.getString("apkDownloadUrl", null)
        state.edit().remove("apkDownloadId").remove("apkDownloadUrl").apply()
        if (url == null || check.available?.apkUrl != url) return
        if (status == DownloadManager.STATUS_FAILED) {
            app.toast(app.getString(R.string.update_download_failed))
            return
        }
        val title = app.getString(R.string.update_complete)
        val body = app.getString(R.string.update_open_downloads, Uri.parse(url).lastPathSegment)
        app.toast("$title. ${app.getString(R.string.update_install_hint)}")
        if (!enabled || !LocalAlerts(app).permitted) return
        val click = PendingIntent.getActivity(app, UPDATE_ID,
            Intent(DownloadManager.ACTION_VIEW_DOWNLOADS), PendingIntent.FLAG_IMMUTABLE)
        post(title, body, click)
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
        val alerts = UpdateAlerts(this)
        val visibility = if (alerts.enabled && LocalAlerts(this).permitted)
            DownloadManager.Request.VISIBILITY_VISIBLE else DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED
        val request = DownloadManager.Request(uri)
            .setTitle(name)
            .setMimeType("application/vnd.android.package-archive")
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            .setNotificationVisibility(visibility)
        val id = getSystemService(DownloadManager::class.java).enqueue(request)
        check(id >= 0)
        alerts.track(id, url)
    }
        .onSuccess { toast(getString(R.string.update_started)) }
        .onFailure { toast(getString(R.string.update_retry)) }
}

/** Download Manager can finish after the app process has exited. Never trust the broadcast alone. */
class ApkCompletionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1)
        val app = context.applicationContext
        val alerts = UpdateAlerts(app)
        if (!alerts.tracking(id)) return
        val pending = goAsync()
        thread(name = "Sesle download status") {
            val status = runCatching { downloadStatus(app, id) }.getOrNull()
            app.mainExecutor.execute {
                try {
                    if (status != null) alerts.finishDownload(id, status)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    internal fun downloadStatus(context: Context, id: Long): Int? {
        val query = DownloadManager.Query().setFilterById(id)
        return context.getSystemService(DownloadManager::class.java).query(query)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            else null
        }
    }
}
