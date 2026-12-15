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
import pl.jldgroup.ember.settings.ClaudeModel
import pl.jldgroup.ember.R
import java.io.IOException

/**
 * Anthropic Messages API over plain HTTP. The official Java SDK is a 40 MB jar built on
 * reflection, which does not survive R8 here and would dwarf a 2 MB keyboard.
 */
class AnthropicClient(
    private val apiKeyProvider: () -> String,
    private val modelProvider: () -> ClaudeModel,
    private val baseUrl: String = "https://api.anthropic.com",
) : TextAiClient() {

    private fun request(path: String, key: String) = Request.Builder()
        .url("$baseUrl$path")
        .header("x-api-key", key)
        .header("anthropic-version", API_VERSION)

    override fun prewarm() {
        val key = apiKeyProvider()
        if (key.isBlank()) return
        // listing models is free, so warming the connection up never costs tokens
        Http.prewarm("anthropic", Http.text) { request("/v1/models?limit=1", key).get().build() }
    }

    /** Asks for the selected model, which verifies the key and the access to it for free. */
    override suspend fun testConnection(): ApiResult<UiText> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext ApiResult.Err(uiText(R.string.err_no_key), false)
        val model = modelProvider()
        try {
            val resp = Http.text.newCall(request("/v1/models/${model.id}", key).get().build()).awaitReply()
            when {
                resp.isSuccessful -> ApiResult.Ok(uiText(R.string.ok_model_available, model.label))
                resp.code == 401 -> ApiResult.Err(uiText(R.string.err_key_rejected_by, COMPANY), false)
                resp.code == 403 -> ApiResult.Err(uiText(R.string.err_key_forbidden), false)
                resp.code == 404 -> ApiResult.Err(uiText(R.string.err_model_unavailable, model.label), false)
                else -> ApiResult.Err(uiText(R.string.err_server_code, resp.code), true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            ApiResult.Err(describeNetworkError(e), true)
        } catch (_: IllegalArgumentException) {
            ApiResult.Err(uiText(R.string.err_bad_key_chars), false)
        } catch (e: Exception) {
            ApiResult.Err(e.describe(), true)
        }
    }

    override suspend fun complete(system: String, user: String): ApiResult<String> = withContext(Dispatchers.IO) {
        val key = apiKeyProvider()
        if (key.isBlank()) return@withContext ApiResult.Err(uiText(R.string.err_no_key_settings, COMPANY), false)
        val model = modelProvider()

        // set if the API rejects the optional tuning, so the feature keeps working without it
        var plain = false
        var lastErr: UiText = uiText(R.string.err_unknown)
        repeat(3) { attempt ->
            try {
                val req = request("/v1/messages", key)
                    .apply { if (model.serverFallback && !plain) header("anthropic-beta", FALLBACK_BETA) }
                    .post(buildBody(model, system, user, plain).toRequestBody("application/json".toMediaType()))
                    .build()
                val resp = Http.text.newCall(req).awaitReply()
                if (resp.isSuccessful) return@withContext parseMessage(resp.body)
                val detail = errorMessage(resp.body)
                when (resp.code) {
                    400 -> when {
                        // an empty account is reported as an invalid request
                        detail.contains("credit balance", ignoreCase = true) ->
                            return@withContext ApiResult.Err(uiText(R.string.err_no_funds, COMPANY), false)
                        !plain -> {
                            plain = true
                            lastErr = uiText(R.string.err_params_rejected, COMPANY)
                        }
                        else -> return@withContext ApiResult.Err(
                            uiText(R.string.err_request_rejected, COMPANY, detail.ifBlank { "400" }), false
                        )
                    }
                    401 -> return@withContext ApiResult.Err(uiText(R.string.err_bad_api_key, COMPANY), false)
                    402 -> return@withContext ApiResult.Err(uiText(R.string.err_no_funds, COMPANY), false)
                    403 -> return@withContext ApiResult.Err(
                        uiText(R.string.err_request_forbidden, COMPANY), false
                    )
                    404 -> return@withContext ApiResult.Err(
                        uiText(R.string.err_model_unavailable, model.label), false
                    )
                    413 -> return@withContext ApiResult.Err(uiText(R.string.err_too_long, MODEL_NAME), false)
                    429 -> lastErr = uiText(R.string.err_rate_limit, COMPANY, "")
                    529 -> lastErr = uiText(R.string.err_overloaded, COMPANY)
                    in 500..599 -> lastErr = uiText(R.string.err_server_down, COMPANY, resp.code)
                    else -> return@withContext ApiResult.Err(uiText(R.string.err_returned_code, COMPANY, resp.code, ""), false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                lastErr = uiText(R.string.err_from, COMPANY, describeNetworkError(e))
            } catch (_: IllegalArgumentException) {
                // OkHttp quotes the offending header value, which here would be the key itself
                return@withContext ApiResult.Err(uiText(R.string.err_from, COMPANY, uiText(R.string.err_bad_key_chars)), false)
            } catch (e: Exception) {
                lastErr = uiText(R.string.err_bad_response, COMPANY, e.message.toString())
            }
            if (attempt < 2) delay(700L * (attempt + 1))
        }
        ApiResult.Err(lastErr, true)
    }

    private fun buildBody(model: ClaudeModel, system: String, user: String, plain: Boolean): String =
        JSONObject()
            .put("model", model.id)
            // thinking counts towards this cap on models that cannot switch it off, hence the
            // wide margin; only generated tokens are billed
            .put("max_tokens", (user.length + 4096).coerceAtMost(16_000))
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
            .apply {
                if (plain) return@apply
                put("output_config", JSONObject().put("effort", "low"))
                model.thinkingType?.let { put("thinking", JSONObject().put("type", it)) }
                if (model.serverFallback) put("fallbacks", "default")
            }
            .toString()

    /** A 200 can still be a refusal or a cut-off answer, and neither may replace user text. */
    private fun parseMessage(body: String): ApiResult<String> {
        val json = JSONObject(body)
        when (json.optString("stop_reason")) {
            "refusal" -> return ApiResult.Err(uiText(R.string.err_refusal, MODEL_NAME), false)
            "max_tokens", "model_context_window_exceeded" ->
                return ApiResult.Err(uiText(R.string.err_truncated, MODEL_NAME), false)
        }
        val content = json.getJSONArray("content")
        // blocks are picked by type: a thinking block may come before the text
        val text = buildString {
            for (i in 0 until content.length()) {
                val block = content.getJSONObject(i)
                if (block.optString("type") == "text") append(block.getString("text"))
            }
        }.trim()
        return if (text.isEmpty()) ApiResult.Err(uiText(R.string.err_no_text, MODEL_NAME), false) else ApiResult.Ok(text)
    }

    private fun errorMessage(body: String): String = try {
        JSONObject(body).getJSONObject("error").getString("message").take(160)
    } catch (_: Exception) {
        ""
    }

    private companion object {
        const val API_VERSION = "2026-10-21"
        const val FALLBACK_BETA = "server-side-fallback-2026-07-01"
        const val COMPANY = "Anthropic"
        const val MODEL_NAME = "Claude"
    }
}
