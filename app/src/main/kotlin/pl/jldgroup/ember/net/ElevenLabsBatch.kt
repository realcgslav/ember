package pl.jldgroup.ember.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import pl.jldgroup.ember.audio.Wav
import java.io.File
import pl.jldgroup.ember.R
import java.io.IOException
import kotlin.math.sin

/**
 * Scribe v3 batch transcription: POST multipart WAV to /v1/speech-to-text.
 * This is both the "non-realtime" mode and the recovery path when the realtime socket dies.
 */
class ElevenLabsBatch(private val apiKeyProvider: () -> String) {

    /**
     * Opens the connections a dictation will need: HTTP/1.1 for the live socket, HTTP/2 for an
     * upload. No key is attached, the handshake is all that matters.
     */
    fun prewarm() {
        val probe = { Request.Builder().url("https://api.elevenlabs.io/v1/models").head().build() }
        Http.prewarm("elevenlabs-ws", Http.realtime, probe)
        Http.prewarm("elevenlabs-rest", Http.upload, probe)
    }

    /**
     * Exercises the real transcription endpoint with a fraction of a second of tone, because
     * an API key can be scoped per endpoint: a key that transcribes fine still gets a 401 on
     * account endpoints, and testing those would report a working key as broken.
     */
    suspend fun testConnection(): ApiResult<UiText> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext ApiResult.Err(uiText(R.string.err_no_key), false)
        try {
            val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("model_id", MODEL)
                .addFormDataPart(
                    "file", "probe.wav",
                    tinyWav().toRequestBody("audio/wav".toMediaType())
                )
                .build()
            val req = Request.Builder()
                .url(ENDPOINT)
                .header("xi-api-key", key)
                .post(form)
                .build()
            val resp = Http.upload.newCall(req).awaitReply()
            if (resp.isSuccessful) {
                ApiResult.Ok(uiText(R.string.ok_key_transcribes))
            } else {
                classify(resp.code, resp.body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ApiResult.Err(describeNetworkError(e), true)
        } catch (e: Exception) {
            ApiResult.Err(e.describe(), true)
        }
    }

    suspend fun transcribe(wav: File, languageCode: String): ApiResult<String> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext ApiResult.Err(uiText(R.string.err_no_key_settings, NAME), false)
        if (!wav.exists() || Wav.dataBytes(wav) == 0L) return@withContext ApiResult.Err(uiText(R.string.err_empty_recording), false, audioAtFault = true)

        var lastErr: ApiResult.Err = ApiResult.Err(uiText(R.string.err_unknown), true)
        repeat(3) { attempt ->
            try {
                val form = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("model_id", MODEL)
                    .addFormDataPart("file", wav.name, wav.asRequestBody("audio/wav".toMediaType()))
                    .apply { if (languageCode.isNotBlank()) addFormDataPart("language_code", languageCode) }
                    .addFormDataPart("tag_audio_events", "false")
                    .build()
                val req = Request.Builder()
                    .url(ENDPOINT)
                    .header("xi-api-key", key)
                    .post(form)
                    .build()
                val resp = Http.upload.newCall(req).awaitReply()
                if (resp.isSuccessful) {
                    return@withContext ApiResult.Ok(JSONObject(resp.body).getString("text").trim())
                }
                val err = classify(resp.code, resp.body)
                // a rejected key or a bad request will not fix itself on a retry
                if (!err.retryable) return@withContext err
                lastErr = err
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastErr = ApiResult.Err(uiText(R.string.err_from, NAME, describeNetworkError(e)), true)
            } catch (e: Exception) {
                lastErr = ApiResult.Err(uiText(R.string.err_bad_response, NAME, e.message.toString()), true)
            }
            if (attempt < 2) delay(1000L * (attempt + 1))
        }
        lastErr
    }

    /**
     * Keeps the server's own explanation instead of flattening every status into "no signal",
     * and only marks a failure retryable when waiting could actually help.
     */
    private fun classify(code: Int, body: String): ApiResult.Err {
        val detail = detailOf(body)
        return when (code) {
            401 -> ApiResult.Err(uiText(R.string.err_el_key_rejected, suffix(detail)), false)
            403 -> ApiResult.Err(uiText(R.string.err_el_forbidden, suffix(detail)), false)
            404 -> ApiResult.Err(uiText(R.string.err_el_not_found), false)
            400, 422 -> ApiResult.Err(uiText(R.string.err_el_audio_rejected, code, suffix(detail)), false, audioAtFault = true)
            429 -> ApiResult.Err(uiText(R.string.err_rate_limit, NAME, suffix(detail)), true)
            in 500..599 -> ApiResult.Err(uiText(R.string.err_server_down, NAME, code), true)
            else -> ApiResult.Err(uiText(R.string.err_returned_code, NAME, code, suffix(detail)), code !in 400..499)
        }
    }

    private fun suffix(detail: String) = if (detail.isBlank()) "" else ": $detail"

    /** ElevenLabs reports problems as {"detail": {...}} or {"detail": "..."}. */
    private fun detailOf(body: String): String = runCatching {
        val root = JSONObject(body)
        val detail = root.opt("detail")
        if (detail is JSONObject) detail.optString("message").ifBlank { detail.optString("status") }
        else detail as? String ?: root.optString("message")
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: body.take(120)

    /** 400 ms of a quiet tone: past the 100 ms minimum and never mistaken for silence. */
    private fun tinyWav(): ByteArray {
        val rate = Wav.SAMPLE_RATE
        val count = rate * 2 / 5
        val pcm = ByteArray(count * 2)
        for (i in 0 until count) {
            val v = (3000 * sin(2.0 * Math.PI * 440.0 * i / rate)).toInt()
            pcm[i * 2] = (v and 0xFF).toByte()
            pcm[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return Wav.header(pcm.size) + pcm
    }

    private companion object {
        const val NAME = "ElevenLabs"
        const val ENDPOINT = "https://api.elevenlabs.io/v1/speech-to-text"
        const val MODEL = "scribe_v3"
    }
}
