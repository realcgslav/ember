package pl.jldgroup.ember.net

/**
 * A language model that rewrites text. The prompts live here so every provider gets exactly
 * the same instructions; subclasses only know how to talk to their API.
 */
abstract class TextAiClient {

    /**
     * Opens the TLS connection ahead of time (called when the keyboard appears), so the
     * first magic-fix/translate tap pays only for inference, not for the handshake.
     */
    abstract fun prewarm()

    /** One cheap authenticated request, so the user can tell a bad key from a dead network. */
    abstract suspend fun testConnection(): ApiResult<UiText>

    /**
     * Retries transient failures with backoff; input text is never lost — callers keep the
     * original until an Ok result arrives.
     */
    protected abstract suspend fun complete(system: String, user: String): ApiResult<String>

    suspend fun magicFix(text: String, systemPrompt: String): ApiResult<String> =
        edit(systemPrompt, text)

    /**
     * Command mode: [command] is what the user said, [fieldText] is what the field holds.
     * The field content goes last so the stable system prompt stays a cacheable prefix.
     */
    suspend fun runCommand(command: String, fieldText: String, systemPrompt: String): ApiResult<String> =
        complete(
            systemPrompt,
            buildString {
                append("COMMAND:\n").append(command).append("\n\nCURRENT TEXT:\n")
                append(if (fieldText.isBlank()) "(the field is empty)" else fieldText)
            }
        )

    suspend fun translate(text: String, targetLanguage: String): ApiResult<String> =
        edit(Prompts.translate(targetLanguage), text)

    private suspend fun edit(system: String, text: String): ApiResult<String> =
        when (val r = complete(system, Prompts.wrap(text))) {
            is ApiResult.Ok -> ApiResult.Ok(Prompts.unwrap(r.value))
            is ApiResult.Err -> r
        }
}
