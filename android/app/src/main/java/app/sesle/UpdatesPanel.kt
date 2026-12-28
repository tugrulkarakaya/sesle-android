package app.sesle

import java.text.DateFormat
import java.util.Date

internal fun Panels.updatesPanel(): Unit = panel(getString(R.string.updates)) { dialog ->
    val state = updates
    explain(getString(R.string.updates_info))
    val status = column()
    put(status)
    fun render() {
        status.removeAllViews()
        for (feed in listOf(Feed.APP, Feed.MODELS)) {
            val app = feed == Feed.APP
            val name = getString(if (app) R.string.update_version else R.string.update_catalog)
            val value = if (app) BuildConfig.VERSION_NAME + " · " + state.source.title else
                UpdateCatalog.active?.let { "v1 · ${it.revision}" } ?: getString(R.string.update_bundled)
            status.put(label("$name · $value", 16, ink, true), top = 18)
            val checked = state.success(feed)
            val time = if (checked > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(checked)) else getString(R.string.update_pending)
            status.put(prose(getString(R.string.update_checked) + " · " + time, dim, 14), top = 4)
            if (state.failed(feed)) status.put(prose(getString(R.string.update_failed), rust, 14), top = 4)
            if (app && state.lastCheckFoundNoUpdate) {
                status.put(prose(getString(R.string.update_current), ink, 14), top = 4)
            }
            if (app) state.available?.let { update ->
                val notesOnly = state.source == InstallSource.GITHUB && !matchesPublicApk()
                if (notesOnly) status.put(prose(getString(R.string.update_signature), rust, 14), top = 8)
                if (!notesOnly && update.apkUrl != null) {
                    status.put(action(getString(R.string.update_download, update.version)) {
                        home.downloadApk(update.apkUrl)
                    }, top = 10)
                }
                val title = if (state.source == InstallSource.GITHUB) getString(R.string.update_notes) + " · " + update.version
                    else update.title(context)
                status.put(action(title, !notesOnly && update.apkUrl != null) { openBrowserLink(update.url) }, top = 10)
            }
        }
    }
    render()
    DailyUpdates.observeCurrent { if (current(dialog)) render() }
    val check = action(getString(R.string.update_check), true) {}
    check.setOnClickListener {
        check.isEnabled = false
        check.text = getString(R.string.update_busy)
        DailyUpdates.run(home, true) {
            if (current(dialog)) {
                render()
                check.text = getString(R.string.update_check)
                check.isEnabled = true
            }
            if (!home.isDestroyed && !home.isFinishing) home.refreshPage()
        }
    }
    put(check, top = 18)
}
