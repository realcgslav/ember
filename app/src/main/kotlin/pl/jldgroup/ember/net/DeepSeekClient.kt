package pl.jldgroup.ember.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import pl.jldgroup.ember.R
import java.io.IOException

/**
 * DeepSeek chat completions (OpenAI-compatible). Model: deepseek-v4-flash.
 */
class DeepSeekClient(private val apiKeyProvider: () -> String) : TextAiClient() {

    /** Cleared for the process lifetime if the API ever rejects the thinking flag. */
    @Volatile
    private var thinkingFlagSupported = true

    override fun prewarm() {
        val key = apiKeyProvider()
        if (key.isBlank()) return
        Http.prewarm("deepseek", Http.text) {
            Request.Builder()
                .url("https://api.deepseek.com/user/balance")
                .header("Authorization", "Bearer $key")
                .get()
                .build()
        }
    }

    override suspend fun testConnection(): ApiResult<UiText> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext ApiResult.Err(uiText(R.string.err_no_key), false)
        try {
            val req = Request.Builder()
                .url("https://api.deepseek.com/user/balance")
                .header("Authorization", "Bearer $key")
                .get()
                .build()
            val resp = Http.text.newCall(req).awaitReply()
            when {
                resp.isSuccessful -> ApiResult.Ok(uiText(R.string.ok_key_valid))
                resp.code == 401 -> ApiResult.Err(uiText(R.string.err_key_rejected_by, NAME), false)
                resp.code == 402 -> ApiResult.Err(uiText(R.string.err_no_funds, NAME), false)
                else -> ApiResult.Err(uiText(R.string.err_server_code, resp.code), true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ApiResult.Err(describeNetworkError(e), true)
        } catch (e: Exception) {
            ApiResult.Err(e.describe(), true)
        }
    }

    override suspend fun complete(system: String, user: String): ApiResult<String> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext ApiResult.Err(uiText(R.string.err_no_key_settings, NAME), false)

        // rewriting and translating produce roughly as much text as they consume; the margin
        // leaves room for commands that write from scratch and still bounds a runaway answer
        val outputCap = (user.length / 2 + 4096).coerceAtMost(16_384)

        fun buildBody(withThinkingFlag: Boolean) = JSONObject()
            .put("model", "deepseek-v4-flash")
            // temperature only takes effect once thinking is off; low keeps rewrites faithful
            .put("temperature", 0.3)
            .put("max_tokens", outputCap)
            .apply {
                // rewriting and translating need no chain of thought; thinking tokens are
                // pure latency here, often seconds before the first output token
                if (withThinkingFlag) put("thinking", JSONObject().put("type", "disabled"))
            }
            .put(
                // system prompt first and byte-stable, so the prefix cache hits on every call
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user))
            )
            .toString()

        var lastErr: UiText = uiText(R.string.err_unknown)
        repeat(3) { attempt ->
            try {
                val req = Request.Builder()
                    .url("https://api.deepseek.com/chat/completions")
                    .header("Authorization", "Bearer $key")
                    .post(buildBody(thinkingFlagSupported).toRequestBody("application/json".toMediaType()))
                    .build()
                val resp = Http.text.newCall(req).awaitReply()
                if (resp.isSuccessful) {
                    val choice = JSONObject(resp.body).getJSONArray("choices").getJSONObject(0)
                    if (choice.optString("finish_reason") == "length") {
                        return@withContext ApiResult.Err(uiText(R.string.err_truncated, NAME), false)
                    }
                    val content = choice.getJSONObject("message").getString("content").trim()
                    return@withContext if (content.isEmpty()) ApiResult.Err(uiText(R.string.err_no_text, NAME), false)
                    else ApiResult.Ok(content)
                }
                when (resp.code) {
                    401 -> return@withContext ApiResult.Err(uiText(R.string.err_bad_api_key, NAME), false)
                    402 -> return@withContext ApiResult.Err(uiText(R.string.err_no_funds, NAME), false)
                    403 -> return@withContext ApiResult.Err(
                        uiText(R.string.err_request_forbidden, NAME), false
                    )
                    // a schema rejection means this API build doesn't know the flag —
                    // drop it and keep the feature working rather than failing hard
                    400, 422 -> if (thinkingFlagSupported) {
                        thinkingFlagSupported = false
                        lastErr = uiText(R.string.err_params_rejected, NAME)
                    } else {
                        return@withContext ApiResult.Err(uiText(R.string.err_request_rejected, NAME, resp.code.toString()), false)
                    }
                    429 -> lastErr = uiText(R.string.err_rate_limit, NAME, "")
                    in 500..599 -> lastErr = uiText(R.string.err_server_down, NAME, resp.code)
                    else -> return@withContext ApiResult.Err(
                        uiText(R.string.err_returned_code, NAME, resp.code, ""), false
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastErr = uiText(R.string.err_from, NAME, describeNetworkError(e))
            } catch (e: Exception) {
                lastErr = uiText(R.string.err_bad_response, NAME, e.message.toString())
            }
            if (attempt < 2) delay(700L * (attempt + 1))
        }
        ApiResult.Err(lastErr, true)
    }

    private companion object {
        const val NAME = "DeepSeek"
    }
}
