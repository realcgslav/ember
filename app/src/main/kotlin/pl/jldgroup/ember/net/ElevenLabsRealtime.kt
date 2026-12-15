package pl.jldgroup.ember.net

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import pl.jldgroup.ember.R
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Scribe v3 Live over WebSocket.
 * Audio goes out as base64 PCM16LE 16 kHz mono inside JSON frames; transcripts come back as
 * partial_transcript (mutable preview) and committed_transcript (final segment) messages.
 *
 * The client only REPORTS failures — it never owns the audio. The recorder keeps writing the
 * WAV to disk regardless, so a dropped socket can always be recovered via batch upload.
 */
class ElevenLabsRealtime(
    private val apiKey: String,
    private val languageCode: String, // empty = auto-detect
    private val listener: Listener,
    private val client: OkHttpClient = Http.realtime,
    private val baseUrl: String = "wss://api.elevenlabs.io",
) {
    interface Listener {
        fun onPartial(text: String)
        /** A finished segment; blank when the server had nothing to transcribe. */
        fun onCommitted(text: String)
        /** The server answered a flush with "there is nothing (more) to transcribe". */
        fun onNothingToCommit()
        /** Terminal failure of this socket. Caller decides on the batch fallback. */
        fun onFailure(reason: UiText)
        /** The socket closed after [close]. */
        fun onClosedCleanly()
    }

    @Volatile
    private var ws: WebSocket? = null
    private val failed = AtomicBoolean(false)
    private val closing = AtomicBoolean(false)

    /**
     * Frames produced before the session exists. The user speaks from the very first moment,
     * long before the handshake completes, and those words must reach the server too.
     */
    private val backlog = ArrayDeque<String>()
    private var ready = false // guarded by backlog

    val isDead: Boolean get() = failed.get()

    fun connect() {
        val url = buildString {
            append(baseUrl).append("/v1/speech-to-text/realtime")
            append("?model_id=scribe_v3_live")
            append("&audio_format=pcm_16000")
            append("&commit_strategy=vad")
            if (languageCode.isNotBlank()) append("&language_code=$languageCode")
        }
        val req = try {
            Request.Builder().url(url).header("xi-api-key", apiKey).build()
        } catch (_: IllegalArgumentException) {
            // OkHttp quotes the offending header value, which here would be the key itself
            fail(uiText(R.string.err_bad_key_chars))
            return
        }
        ws = client.newWebSocket(req, object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val msg = JSONObject(text)
                    when (val type = msg.optString("message_type")) {
                        "session_started" -> drainBacklog(webSocket)
                        "partial_transcript" -> listener.onPartial(msg.optString("text"))
                        "committed_transcript", "final_transcript",
                        "committed_transcript_with_timestamps", "final_transcript_with_timestamps" ->
                            listener.onCommitted(msg.optString("text"))
                        "commit_throttled", "insufficient_audio_activity" -> listener.onNothingToCommit()
                        "auth_error", "quota_exceeded", "error", "rate_limited",
                        "queue_overflow", "resource_exhausted", "session_time_limit_exceeded",
                        "input_error", "invalid_request", "chunk_size_exceeded",
                        "unaccepted_terms", "transcriber_error" -> fail(UiText.Raw("$type: ${msg.optString("error")}"))
                        else -> if (msg.has("error")) fail(UiText.Raw("$type: ${msg.optString("error")}"))
                    }
                } catch (_: Exception) { /* ignore malformed frames */ }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                // a rejected handshake carries the status; without it the cause is the throwable
                val code = response?.code
                fail(
                    when {
                        code == 401 -> uiText(R.string.err_rt_key_rejected)
                        code == 403 -> uiText(R.string.err_rt_forbidden)
                        code != null -> uiText(R.string.err_server_code, code)
                        else -> t.message?.let { UiText.Raw(it) } ?: uiText(R.string.err_connection_lost)
                    }
                )
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (closing.get()) listener.onClosedCleanly()
                else fail(uiText(R.string.err_rt_closed, code))
            }
        })
    }

    private fun drainBacklog(socket: WebSocket) {
        synchronized(backlog) {
            while (backlog.isNotEmpty()) socket.send(backlog.removeFirst())
            ready = true
        }
    }

    /** Queues a PCM chunk. Returns false when the socket is dead and the audio went nowhere. */
    fun sendAudio(pcm: ByteArray, commit: Boolean = false): Boolean {
        if (failed.get()) return false
        val frame = JSONObject()
            .put("message_type", "input_audio_chunk")
            .put("audio_base_64", Base64.getEncoder().encodeToString(pcm))
            .put("commit", commit)
            .put("sample_rate", 16000)
            .toString()
        // the lock keeps the order: nothing may overtake frames still being drained
        synchronized(backlog) {
            if (!ready) {
                backlog.addLast(frame)
                return true
            }
            return ws?.send(frame) ?: false
        }
    }

    /**
     * Asks the server to transcribe whatever audio is still buffered. The socket deliberately
     * stays open: closing here would tear the connection down before the final transcript
     * comes back, losing the last thing the user said.
     */
    fun flush(): Boolean =
        // 100 ms of silence + commit=true pushes the VAD buffer through
        sendAudio(SILENCE, commit = true)

    /** The server drops a session that sends nothing for 15 s, which a pause easily exceeds. */
    fun keepAlive(): Boolean = sendAudio(SILENCE)

    /** Polite close, once the caller has the transcript it was waiting for. */
    fun close() {
        closing.set(true)
        ws?.close(1000, "done")
    }

    fun cancel() {
        closing.set(true)
        failed.set(true)
        try { ws?.cancel() } catch (_: Exception) {}
    }

    private fun fail(reason: UiText) {
        if (!failed.getAndSet(true)) listener.onFailure(reason)
    }

    private companion object {
        val SILENCE = ByteArray(3200)
    }
}
