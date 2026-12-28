package app.sesle

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal const val DAY_MS = 86_400_000L
internal enum class Feed(val path: String, val limit: Int) {
    MODELS("contents/catalog/v1/manifest.json", 65536),
    APP("releases?per_page=30", 1048576)
}

internal data class Download(val body: String, val etag: String)

/** A 304 is only useful when a validated copy for that ETag is still on disk. */
private fun download(feed: Feed, etag: String): Download? {
    val url = URL("https://api.github.com/repositories/1512836154/" + feed.path)
    val request = url.openConnection() as HttpsURLConnection
    try {
        request.instanceFollowRedirects = false
        request.connectTimeout = 5000
        request.readTimeout = 7000
        request.useCaches = false
        request.setRequestProperty("User-Agent", "Sesle-Updates")
        request.setRequestProperty("Accept", if (feed == Feed.MODELS) "application/vnd.github.raw+json" else "application/vnd.github+json")
        if (etag.isNotEmpty()) request.setRequestProperty("If-None-Match", etag)
        val code = request.responseCode
        if (code == 304 && etag.isNotEmpty()) return null
        check(code == 200 && request.contentLengthLong <= feed.limit)
        val out = ByteArrayOutputStream()
        request.inputStream.use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                check(out.size() + count <= feed.limit)
                out.write(buffer, 0, count)
            }
        }
        return Download(out.toString("UTF-8"), request.getHeaderField("ETag").orEmpty())
    } finally {
        request.disconnect()
    }
}

internal class UpdateCheck(
    private val store: SharedPreferences,
    val source: InstallSource = InstallSource.GITHUB,
    private val queryPlay: () -> Int = { error("Play client missing") }
) {
    private val sameSource get() = store.getString("installer", InstallSource.GITHUB.name) == source.name
    val available: AppUpdate? get() {
        if (!sameSource) return null
        return when (source) {
            InstallSource.PLAY -> store.getInt("playCode", 0).takeIf { it > BuildConfig.VERSION_CODE }?.let {
                AppUpdate("https://play.google.com/store/apps/details?id=" + BuildConfig.APPLICATION_ID, it)
            }
            InstallSource.GITHUB -> AndroidReleases.update(store.getString("tag", "").orEmpty(),
                store.getInt("apkBuild", 0))
        }
    }

    fun success(feed: Feed) = if (feed == Feed.APP && !sameSource) 0L else store.getLong("$feed.ok", 0)
    fun failed(feed: Feed) = (feed != Feed.APP || sameSource) && store.getBoolean("$feed.failed", false)

    val lastCheckFoundNoUpdate: Boolean
        get() = success(Feed.APP) > 0 && !failed(Feed.APP) && available == null

    private fun resetChangedSource() {
        if (sameSource) return
        store.edit().putString("installer", source.name).remove("tag").remove("apkBuild").remove("playCode")
            .remove("APP.ok").remove("APP.attempt").remove("APP.failed").remove("APP.etag").apply()
    }

    fun restore() {
        val raw = store.getString("catalog", null) ?: return
        UpdateCatalog.active = runCatching { UpdateCatalog.verify(raw) }.getOrNull()
        if (UpdateCatalog.active == null) store.edit().remove("catalog")
            .remove("MODELS.etag").remove("MODELS.ok").remove("MODELS.failed").apply()
    }

    fun check(force: Boolean, now: Long = System.currentTimeMillis(),
              fetch: (Feed, String) -> Download? = ::download) {
        resetChangedSource()
        for (feed in Feed.entries) {
            val last = if (failed(feed)) store.getLong("$feed.attempt", 0) else success(feed)
            val delay = if (failed(feed)) DAY_MS / 24 else DAY_MS
            if (!force && last > 0 && now - last in 0 until delay) continue
            try {
                val edit = store.edit()
                val result = if (feed == Feed.APP && source == InstallSource.PLAY) {
                    edit.putInt("playCode", queryPlay())
                    null
                } else {
                    // Older clients cached the tag alone. Refresh that response once for asset metadata.
                    val legacy = feed == Feed.APP && !store.contains("apkBuild")
                    fetch(feed, if (legacy) "" else store.getString("$feed.etag", "").orEmpty())
                }
                var next: UpdateCatalog? = null
                if (result != null) {
                    when (feed) {
                        Feed.MODELS -> {
                            val candidate = UpdateCatalog.verify(result.body)
                            val previous = store.getInt("revision", 0)
                            require(candidate.revision > previous || (candidate.revision == previous &&
                                store.getString("catalog", result.body) == result.body))
                            edit.putString("catalog", result.body).putInt("revision", candidate.revision)
                            next = candidate
                        }
                        Feed.APP -> {
                            val release = AndroidReleases.release(result.body)
                            edit.putString("tag", release.tag).putInt("apkBuild", release.build)
                        }
                    }
                    edit.putString("$feed.etag", result.etag)
                }
                edit.putLong("$feed.ok", now).putBoolean("$feed.failed", false).apply()
                if (next != null) UpdateCatalog.active = next
            } catch (_: Exception) {
                store.edit().putLong("$feed.attempt", now).putBoolean("$feed.failed", true).apply()
            }
        }
    }
}

internal val Context.updates get() = UpdateCheck(
    getSharedPreferences("updates", Context.MODE_PRIVATE), installSource(), applicationContext::playVersion
)

internal object DailyUpdates {
    private const val JOB = 8401
    private val serial = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val waiting = mutableListOf<() -> Unit>()
    private var running = false

    fun observeCurrent(done: () -> Unit) {
        if (running) waiting.add(done)
    }

    fun start(context: Context) {
        if (Build.FINGERPRINT == "robolectric") return
        val app = context.applicationContext
        serial.execute {
            app.updates.restore()
            val jobs = app.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(JOB) == null) schedule(app)
        }
    }

    // Schedule relative to the actual check. A periodic job can fire early and miss a whole day.
    fun schedule(context: Context) {
        val state = context.updates
        val now = System.currentTimeMillis()
        val next = Feed.entries.minOf { feed ->
            val checked = state.success(feed)
            if (state.failed(feed)) DAY_MS / 24
            else (DAY_MS - (now - checked)).coerceIn(60_000, DAY_MS)
        }
        val job = JobInfo.Builder(JOB, ComponentName(context, UpdateJob::class.java))
            .setPersisted(true).setMinimumLatency(next)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build()
        context.getSystemService(JobScheduler::class.java).schedule(job)
    }

    fun run(context: Context, force: Boolean = false, done: () -> Unit = {}) {
        if (Build.FINGERPRINT == "robolectric") return
        val app = context.applicationContext
        waiting.add(done)
        if (running) return
        running = true
        serial.execute {
            try {
                app.updates.check(force)
            } finally {
                main.post {
                    running = false
                    runCatching { UpdateAlerts(app).refresh() }
                    val callbacks = waiting.toList()
                    waiting.clear()
                    callbacks.forEach { it() }
                }
            }
        }
    }
}

class UpdateJob : JobService() {
    private var active: JobParameters? = null
    override fun onStartJob(params: JobParameters): Boolean {
        active = params
        DailyUpdates.run(this) {
            if (params === active) {
                active = null
                jobFinished(params, false)
                DailyUpdates.schedule(applicationContext)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        active = null
        return true
    }
}
