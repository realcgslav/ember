package pl.jldgroup.ember.settings

import android.content.Context
import android.content.SharedPreferences
import pl.jldgroup.ember.net.Prompts
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * App settings. Plain SharedPreferences (MODE_PRIVATE) — keys never leave the device
 * except in request headers to their respective APIs.
 */
class Prefs(context: Context) {
    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("ember_prefs", Context.MODE_PRIVATE)

    var elevenLabsKey: String
        get() = readSecret("el_key_enc", "el_key")
        set(v) = writeSecret("el_key_enc", "el_key", v)

    var deepSeekKey: String
        get() = readSecret("ds_key_enc", "ds_key")
        set(v) = writeSecret("ds_key_enc", "ds_key", v)

    var anthropicKey: String
        get() = readSecret("an_key_enc", "an_key")
        set(v) = writeSecret("an_key_enc", "an_key", v)

    var aiProvider: AiProvider
        get() = AiProvider.resolve(
            sp.getString("ai_provider", null),
            hasDeepSeekKey = { deepSeekKey.isNotBlank() },
            hasAnthropicKey = { anthropicKey.isNotBlank() },
        )
        set(v) = sp.edit().putString("ai_provider", v.id).apply()

    var claudeModel: ClaudeModel
        get() = ClaudeModel.fromId(sp.getString("claude_model", null))
        set(v) = sp.edit().putString("claude_model", v.id).apply()

    /** Key of the provider that currently handles the text operations. */
    val aiKey: String
        get() = when (aiProvider) {
            AiProvider.DEEPSEEK -> deepSeekKey
            AiProvider.ANTHROPIC -> anthropicKey
        }

    /** Decrypts every key ahead of time; call off the main thread. */
    fun warmUp() {
        elevenLabsKey
        deepSeekKey
        anthropicKey
    }

    /**
     * Reads the encrypted value, transparently migrating anything left in plaintext. Keystore
     * round trips are slow, so the result stays in memory for the life of the process.
     */
    private fun readSecret(encKey: String, legacyKey: String): String {
        secretCache[encKey]?.let { return it }
        val stored = sp.getString(encKey, null)
        if (stored != null) {
            Secrets.decrypt(stored)?.let { plain ->
                // a newer value typed meanwhile must win
                return secretCache.putIfAbsent(encKey, plain) ?: plain
            }
        }
        val legacy = sp.getString(legacyKey, null)
        if (!legacy.isNullOrBlank()) {
            writeSecret(encKey, legacyKey, legacy)
            return legacy
        }
        // an undecryptable value is not cached: the keystore may recover
        if (stored == null) secretCache.putIfAbsent(encKey, "")
        return secretCache[encKey] ?: ""
    }

    /** Visible at once; encryption runs in the background, and only for the latest value. */
    private fun writeSecret(encKey: String, legacyKey: String, value: String) {
        val trimmed = value.trim()
        secretCache[encKey] = trimmed
        secretWriter.execute {
            if (secretCache[encKey] != trimmed) return@execute
            val editor = sp.edit()
            val encrypted = if (trimmed.isEmpty()) null else Secrets.encrypt(trimmed)
            when {
                trimmed.isEmpty() -> editor.remove(encKey).remove(legacyKey)
                // drop any plaintext copy left over from an older install
                encrypted != null -> editor.putString(encKey, encrypted).remove(legacyKey)
                // keystore unavailable: the app still has to work, so fall back to plain storage
                else -> editor.putString(legacyKey, trimmed).remove(encKey)
            }
            editor.apply()
        }
    }

    /** true = Scribe v3 Live (websocket), false = Scribe v3 batch (upload after stop) */
    var useRealtime: Boolean
        get() = sp.getBoolean("use_realtime", true)
        set(v) = sp.edit().putBoolean("use_realtime", v).apply()

    /**
     * ISO 639-3 code the transcription runs in; empty = auto-detect. Values are normalised on
     * the way in and out, so a two-letter code saved by an older build stops silently failing.
     */
    var transcriptionLanguage: String
        get() = SpeechLanguages.normalize(sp.getString("stt_lang", "") ?: "")
        set(v) = sp.edit().putString("stt_lang", SpeechLanguages.normalize(v)).apply()

    /** Target language for translation, e.g. "en", "pl" */
    var targetLanguage: String
        get() = sp.getString("target_lang", "en") ?: "en"
        set(v) = sp.edit().putString("target_lang", v.trim()).apply()

    /** Auto-translate right after transcription finishes */
    var autoTranslate: Boolean
        get() = sp.getBoolean("auto_translate", false)
        set(v) = sp.edit().putBoolean("auto_translate", v).apply()

    var magicPrompt: String
        get() = magicPromptOrDefault(sp.getString("magic_prompt", null))
        // the default is never stored, so an improved one reaches everybody who did not edit it
        set(v) = sp.edit().apply {
            if (v == DEFAULT_MAGIC_PROMPT) remove("magic_prompt") else putString("magic_prompt", v)
        }.apply()

    /** Ids of the toolbar buttons the user wants on screen. */
    var visibleTools: Set<String>
        // getStringSet hands back a set that must not be mutated, so copy it out
        get() = sp.getStringSet("visible_tools", null)?.toSet() ?: ToolbarItem.allIds
        set(v) = sp.edit().putStringSet("visible_tools", v.toSet()).apply()

    var toolbarAlignment: String
        get() = sp.getString("toolbar_align", ToolbarAlignment.JUSTIFY.id) ?: ToolbarAlignment.JUSTIFY.id
        set(v) = sp.edit().putString("toolbar_align", v).apply()

    var themeMode: ThemeMode
        get() = ThemeMode.fromId(sp.getString("theme", null))
        set(v) = sp.edit().putString("theme", v.id).apply()

    /** Speech is treated as an instruction for the AI instead of text to insert. */
    var commandMode: Boolean
        get() = sp.getBoolean("command_mode", false)
        set(v) = sp.edit().putBoolean("command_mode", v).apply()

    var commandPrompt: String
        get() = sp.getString("command_prompt", DEFAULT_COMMAND_PROMPT) ?: DEFAULT_COMMAND_PROMPT
        set(v) = sp.edit().putString("command_prompt", v).apply()

    companion object {
        /** Shared, because the keyboard and the settings screen hold separate instances. */
        private val secretCache = ConcurrentHashMap<String, String>()
        private val secretWriter = Executors.newSingleThreadExecutor { Thread(it, "secrets") }

        val DEFAULT_MAGIC_PROMPT get() = Prompts.MAGIC

        /** The default up to 1.3.0; older builds stored it when it was restored by hand. */
        private val LEGACY_MAGIC_PROMPT = """
            You are a text editor. You receive raw speech-to-text transcription and rewrite it as natural written text.
            Fix grammar, punctuation and obvious transcription mistakes. Remove filler words and false starts.
            Keep the meaning, tone and language of the original. Do not use em dashes or semicolons —
            prefer plain sentences with commas and periods. Output ONLY the rewritten text, nothing else.
        """.trimIndent()

        fun magicPromptOrDefault(saved: String?): String =
            if (saved == null || saved == LEGACY_MAGIC_PROMPT) DEFAULT_MAGIC_PROMPT else saved

        val DEFAULT_COMMAND_PROMPT = """
            You are a writing assistant inside a keyboard. The user speaks a command out loud.
            You receive that command and the current content of the text field, which may be empty.
            Carry out the command and output ONLY the text that should end up in the field.
            When the field has content, the command normally refers to it: rewrite it, shorten it,
            expand it, change its tone, translate it or fix it. Return the full resulting text,
            not just the changed part.
            When the field is empty, write the requested text from scratch.
            Never explain what you did, never add a preamble, never wrap the answer in quotes.
            Reply in the language of the command unless the command asks for another one.
            Write natural written prose. Do not use em dashes or semicolons, prefer plain sentences
            with commas and periods.
        """.trimIndent()
    }
}
