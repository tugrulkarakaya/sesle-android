package app.sesle.speech

import okhttp3.*
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.concurrent.CancellationException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** PCM16 sent in 200 ms frames. Only the accumulated final segments leave this class. */
internal class Live(private val factory: WebSocket.Factory? = null) : WebSocketListener() {
    private val done = CountDownLatch(1)
    private val parts = mutableListOf<String>()
    private var requested = 0
    private var received = 0
    private var sent = 0
    private var finishing = false
    private var error: UserError? = null
    private var socket: WebSocket? = null
    private var closed = false

    @Synchronized fun connect(host: String, token: String, language: SpokenLanguage) {
        require(validWorker(host))
        if (closed) throw CancellationException()
        socket = (factory ?: speechClient).newWebSocket(Request.Builder()
            .url(host + "/live" + language.code?.let { "?language=$it" }.orEmpty())
            .header("Authorization", "Bearer $token").build(), this)
    }

    @Synchronized fun feed(samples: ShortArray, count: Int, last: Boolean = false) {
        error?.let { throw it }
        if (closed) throw CancellationException()
        // Retain the last frame for an explicit commit when Stop is pressed.
        while (count - sent > FRAME || (last && count > sent)) {
            val n = minOf(count - sent, FRAME)
            // Stop immediately after a 20s boundary must not create a near-empty final segment.
            val boundary = (sent + n) % (20 * 16000) == 0
            val shortTail = count - sent - n < 2 * FRAME
            if (!last && boundary && shortTail) break
            val bytes = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
            bytes.asShortBuffer().put(samples, sent, n)
            sent += n
            finishing = last && sent == count
            val commit = finishing || (boundary && !shortTail)
            if (commit) requested++
            val payload = JSONObject().put("message_type", "input_audio_chunk")
                .put("audio_base_64", Base64.getEncoder().encodeToString(bytes.array()))
                .put("sample_rate", 16000).put("commit", commit)
            if (socket?.send(payload.toString()) != true) throw UserError(SpeechIssue.LIVE_CONNECTION)
            error?.let { throw it }
        }
    }

    fun finish(): String {
        if (!done.await(15, TimeUnit.SECONDS)) throw UserError(SpeechIssue.TIMEOUT)
        synchronized(this) {
            if (closed) throw CancellationException()
            error?.let { throw it }
            return parts.joinToString(" ").trim()
        }
    }

    @Synchronized override fun onMessage(webSocket: WebSocket, text: String) {
        if (closed || done.count == 0L) return
        val data = runCatching { JSONObject(text) }.getOrNull() ?: return fail()
        when (data.optString("message_type")) {
            "committed_transcript" -> {
                val segment = data.opt("text") as? String ?: return fail()
                segment.trim().takeIf { it.isNotEmpty() }?.let(parts::add)
                received++
                if (finishing && received >= requested) done.countDown()
            }
            "partial_transcript", "session_started", "committed_transcript_with_timestamps", "keepalive" -> Unit
            "auth_error", "unaccepted_terms" -> fail(UserError(SpeechIssue.LIVE_ACCESS))
            "quota_exceeded" -> fail(UserError(SpeechIssue.LIVE_QUOTA))
            "throttled", "rate_limited", "queue_overflow", "resource_exhausted" ->
                fail(UserError(SpeechIssue.LIVE_LIMIT))
            "insufficient_audio_activity" -> fail(UserError(SpeechIssue.NO_SPEECH))
            "invalid_request", "input_error", "chunk_size_exceeded" -> fail(UserError(SpeechIssue.LIVE_SETTINGS))
            "session_time_limit_exceeded" -> fail(UserError(SpeechIssue.LIVE_EXPIRED))
            else -> if (data.has("error") || data.optString("message_type").contains("error")) fail()
        }
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        if (response != null && response.code != 101) {
            fail(serverError(response.code, provider = Provider.WORKER, retryAfter = response.header("Retry-After")))
        } else fail(UserError(SpeechIssue.LIVE_CONNECTION))
    }
    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = fail()

    @Synchronized private fun fail(reason: UserError = UserError(SpeechIssue.LIVE_CONNECTION)) {
        if (closed || done.count == 0L) return
        error = reason
        done.countDown()
    }

    @Synchronized fun close() {
        if (closed) return
        closed = true
        socket?.cancel()
        done.countDown()
    }

    private companion object {
        const val FRAME = 3200
    }
}
