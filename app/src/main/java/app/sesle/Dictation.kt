package app.sesle

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.sesle.speech.*
import app.sesle.telemetry.Measurement
import app.sesle.telemetry.Mode
import app.sesle.telemetry.Outcome
import java.util.concurrent.CancellationException
import kotlin.math.abs

fun Context.hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

private const val RATE = SAMPLE_RATE
internal const val LIMIT = 5 * 60

enum class Phase { IDLE, RECORDING, TRANSCRIBING, FORMATTING }

interface Listener {
    fun phaseChanged(phase: Phase)
    fun meter(seconds: Int, amplitude: Float)
    fun finished(result: Transcript)
    fun composed(result: DraftPair) {}
    fun failed(reason: String)
    fun elapsed(model: Model, ms: Long) {}
}

internal interface RecordingControls {
    fun start(packageName: String? = null)
    fun startCompose(previous: DraftPair? = null)
    fun stop()
    fun cancel()
}

/** One session per user gesture. All view updates and session changes are confined to the main thread. */
class Dictation(
    private val context: Context, private val listener: Listener,
    private val saveTranscript: Boolean = true
) : RecordingControls {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = Preferences(context)
    private var current: Session? = null
    var phase = Phase.IDLE
        private set

    val composing: Boolean get() = current?.writing == true

    private class Session(val host: String?, model: Model, compose: Boolean, router: RouterOptions) {
        @Volatile var writing = compose
        var captured = false
        @Volatile var stop = false
        @Volatile var cancelled = false
        val speech = SpeechSession(model, host, router.route, router.editor)
        @Volatile var stoppedAt = 0L
        var duration = 0
    }

    override fun start(packageName: String?) = begin(packageName, false, null)
    override fun startCompose(previous: DraftPair?) = begin(null, true, previous)

    // The bubble may opt in while recording. Never switch back to automatic insertion.
    fun switchToCompose(): Boolean {
        val session = current ?: return false
        return synchronized(session) {
            if (phase != Phase.RECORDING || session.captured || session.stop || session.cancelled) false
            else { session.writing = true; true }
        }
    }

    private fun begin(packageName: String?, compose: Boolean, previous: DraftPair?) {
        if (current != null) return
        if (!context.hasMic()) return listener.failed(context.getString(R.string.err_mic_permission))
        if (!prefs.hasKey) return listener.failed(context.getString(R.string.err_connection_missing))
        val model = prefs.model
        val host = if (model.worker) prefs.workerUrl ?: return listener.failed(context.getString(R.string.err_worker_address)) else null
        if (host != null && !validWorker(host)) return listener.failed(context.getString(R.string.err_worker_address))
        val route = prefs.writingRoute
        val clean = prefs.cleanup
        fun taskFor(writing: Boolean): WritingTask? = when {
            writing && previous != null -> WritingTask.REVISE
            writing -> WritingTask.COMPOSE
            clean -> WritingTask.EDIT
            else -> null
        }
        val initialTask = taskFor(compose)
        if (initialTask != null && !prefs.available(route.plan.writer(initialTask)))
            return listener.failed(context.getString(R.string.writer_missing, context.getString(initialTask.label)))
        val session = Session(host, model, compose, route.router ?: RouterOptions())
        val language = prefs.spokenLanguage
        val style = prefs.styleFor(packageName)
        current = session
        update(Phase.RECORDING)
        var writingAt = 0L
        fun report(outcome: Outcome, issue: SpeechIssue? = null) {
            if (session.stoppedAt == 0L || session.cancelled) return
            val now = SystemClock.elapsedRealtime()
            val task = taskFor(session.writing)
            val mode = when (task) {
                WritingTask.EDIT -> Mode.EDIT
                WritingTask.COMPOSE -> Mode.COMPOSE
                WritingTask.REVISE -> Mode.REVISE
                null -> Mode.DICTATE
            }
            context.diagnostics.telemetry.record(Measurement(model, mode, task?.let { route.plan.writer(it).provider },
                outcome, now - session.stoppedAt, if (writingAt == 0L) 0L else now - writingAt, issue))
        }
        Thread({
            try {
                val key = try { prefs.readKey(model.provider, host) } catch (_: Exception) {
                    throw RecordingError(R.string.err_key_missing)
                }
                if (session.cancelled) return@Thread
                val formatting = {
                    writingAt = SystemClock.elapsedRealtime()
                    deliver(session) { update(Phase.FORMATTING) }
                }
                if (route != prefs.writingRoute) throw RecordingError(R.string.compose_route_changed)
                session.speech.begin(key, language)
                val audio = capture(session)
                if (session.cancelled) return@Thread
                if (session.stoppedAt == 0L) session.stoppedAt = SystemClock.elapsedRealtime()
                deliver(session) { update(Phase.TRANSCRIBING) }
                // Seal the mode even for the automatic time limit. Never send spoken instructions
                // to the normal editor, local snippet expander, history or automatic insertion.
                val writing = synchronized(session) {
                    session.captured = true
                    session.writing
                }
                if (route != prefs.writingRoute) throw RecordingError(R.string.compose_route_changed)
                // Only after the bubble seals the mode do we need the corresponding text credential.
                // No unused provider sees the audio, text or a previous draft.
                val task = taskFor(writing)
                val pin = task?.let { route.plan.pinned[it] }
                if (pin != null) {
                    if (!prefs.available(pin)) throw RecordingError(R.string.err_writer_disconnected)
                    val writerHost = route.worker.takeIf { pin.provider == Provider.WORKER }
                    val secret = if (pin.provider == model.provider) key else try {
                        prefs.readKey(pin.provider, writerHost)
                    } catch (_: Exception) { throw RecordingError(R.string.err_key_missing) }
                    if (route != prefs.writingRoute) throw RecordingError(R.string.compose_route_changed)
                    session.speech.selectWriter(WritingAccess(pin, secret, writerHost))
                }
                if (writing) {
                    val drafts = session.speech.compose(audio, previous, formatting)
                    deliver(session) {
                        current = null
                        update(Phase.IDLE)
                        if (prefs.hasKey && route == prefs.writingRoute) {
                            report(Outcome.SUCCESS)
                            LocalAlerts(context).composed()
                            listener.composed(drafts)
                        } else {
                            report(Outcome.FAILURE)
                            listener.failed(context.getString(R.string.compose_route_changed))
                        }
                    }
                    return@Thread
                }
                val remote = session.speech.finish(audio, clean, style, formatting)
                if (session.cancelled) return@Thread
                val result = try {
                    PhraseStore(context).read().applyTo(remote, language)
                } catch (_: Exception) {
                    // Do not insert unchecked text automatically when personal rules cannot be read.
                    deliver(session) { context.toast(context.getString(R.string.lex_failure)) }
                    Transcript(remote.original ?: remote.text, rawFallback = true)
                }
                deliver(session) {
                    report(if (result.rawFallback) Outcome.FALLBACK else Outcome.SUCCESS)
                    listener.elapsed(model, SystemClock.elapsedRealtime() - session.stoppedAt)
                    current = null
                    update(Phase.IDLE)
                    Journal(context).onResult(result.text, session.duration, saveTranscript) { state ->
                        LocalAlerts(context).update(state)
                    }
                    listener.finished(result)
                }
            } catch (_: CancellationException) {
                // An explicit cancellation invalidates all pending callbacks.
            } catch (e: Exception) {
                deliver(session) {
                    current = null
                    update(Phase.IDLE)
                    report(Outcome.FAILURE, safeError(e).issue)
                    listener.failed(context.errorLabel(e))
                }
            } finally { session.speech.cancel() }
        }, "Sesle-dictation").start()
    }

    override fun stop() {
        if (phase == Phase.RECORDING) current?.let {
            if (!it.stop) it.stoppedAt = SystemClock.elapsedRealtime()
            it.stop = true
        }
    }

    override fun cancel() {
        val session = current ?: return
        current = null
        session.cancelled = true
        session.speech.cancel()
        update(Phase.IDLE)
    }

    private fun update(next: Phase) {
        phase = next
        listener.phaseChanged(next)
    }

    private fun deliver(session: Session, block: () -> Unit) {
        main.post { if (current === session) block() }
    }

    @SuppressLint("MissingPermission")
    private fun capture(session: Session): ByteArray {
        val minBuffer = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) throw RecordingError(R.string.err_mic_busy)
        val recorder = try {
            AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer * 2, RATE / 2))
        } catch (_: Exception) {
            throw RecordingError(R.string.err_mic_permission)
        }
        val samples = ShortArray(RATE * LIMIT)
        var count = 0
        var voiced = 0
        try {
            if (session.cancelled) throw CancellationException()
            if (session.stop) throw RecordingError(R.string.err_too_short)
            recorder.startRecording()
            if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw RecordingError(R.string.err_mic_open)
            }
            val start = SystemClock.elapsedRealtime()
            deliver(session) { listener.meter(0, 0f) }
            var last = start
            var lastSample = start
            var checkMic = start + 500
            var peak = 0
            var warned = false
            while (!session.stop && !session.cancelled && count < samples.size) {
                val now = SystemClock.elapsedRealtime()
                if (now - start >= LIMIT * 1000) break
                if (!warned && now - start >= (LIMIT - 60) * 1000L) {
                    warned = true
                    deliver(session) { context.toast(context.getString(R.string.minute_warning)) }
                }
                if (now >= checkMic) {
                    checkMic = now + 500
                    if (recorder.activeRecordingConfiguration?.isClientSilenced == true) {
                        throw RecordingError(R.string.err_mic_muted)
                    }
                }
                val size = recorder.read(samples, count, minOf(1024, samples.size - count),
                    AudioRecord.READ_NON_BLOCKING)
                if (size < 0) throw RecordingError(R.string.err_mic_interrupted)
                if (size == 0) {
                    if (now - lastSample > 2_000) throw RecordingError(R.string.err_mic_permission)
                    Thread.sleep(15)
                    continue
                }
                lastSample = now
                for (index in count until count + size) {
                    val level = abs(samples[index].toInt())
                    if (level > 140) voiced++
                    peak = maxOf(peak, level)
                }
                count += size
                if (!session.cancelled) session.speech.feed(samples, count)
                if (now - last > 65) {
                    val amplitude = (peak / 6000f).coerceAtMost(1f)
                    deliver(session) { listener.meter(((now - start) / 1000).toInt(), amplitude) }
                    last = now
                    peak = 0
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            throw RecordingError(R.string.err_mic_permission)
        } catch (_: IllegalStateException) {
            throw RecordingError(R.string.err_mic_open)
        } finally {
            runCatching { recorder.stop() }
            recorder.release()
        }
        if (session.cancelled) throw CancellationException()
        if (count < RATE / 3) throw RecordingError(R.string.err_too_short)
        if (voiced < 120) throw RecordingError(R.string.err_no_speech)
        session.duration = (count + RATE / 2) / RATE
        if (!session.stop) deliver(session) { context.toast(context.getString(R.string.limit_stop)) }
        if (session.speech.streaming) {
            session.speech.feed(samples, count, last = true)
            return ByteArray(0)
        }
        return pcmToWav(samples, count)
    }
}
