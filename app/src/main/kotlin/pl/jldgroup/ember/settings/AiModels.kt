package pl.jldgroup.ember.settings

import androidx.annotation.StringRes
import pl.jldgroup.ember.R

/** Who handles magic fixes, translations and commands. Transcription is always ElevenLabs. */
enum class AiProvider(val id: String, val label: String, val company: String) {
    DEEPSEEK("deepseek", "DeepSeek", "DeepSeek"),
    ANTHROPIC("anthropic", "Claude", "Anthropic");

    companion object {
        /**
         * An explicit choice always wins. Without one, the only key the user entered decides,
         * so installs that predate this setting stay on DeepSeek and a lone Anthropic key
         * works without visiting another setting.
         */
        fun resolve(savedId: String?, hasDeepSeekKey: () -> Boolean, hasAnthropicKey: () -> Boolean): AiProvider =
            entries.firstOrNull { it.id == savedId }
                ?: if (hasAnthropicKey() && !hasDeepSeekKey()) ANTHROPIC else DEEPSEEK
    }
}

/**
 * Claude models offered in settings. Each one switches thinking off differently: rewriting
 * and translating need no chain of thought, so it would only add latency.
 *
 * @param thinkingType value of `thinking.type`, or null where thinking cannot be turned off
 * @param serverFallback whether the API may retry a refused request on another model
 */
enum class ClaudeModel(
    val id: String,
    val label: String,
    @param:StringRes val hint: Int,
    val thinkingType: String?,
    val serverFallback: Boolean,
) {
    HAIKU("claude-haiku-5-5", "Haiku 5.5", R.string.model_haiku_hint, "disabled", false),
    SONNET("claude-sonnet-5-5", "Sonnet 5.5", R.string.model_sonnet_hint, "between_tools", true),
    OPUS("claude-opus-5-5", "Opus 5.5", R.string.model_opus_hint, null, true);

    companion object {
        val DEFAULT = HAIKU

        /** Unknown ids (a model dropped in a later version) fall back to the default. */
        fun fromId(id: String?): ClaudeModel = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}
