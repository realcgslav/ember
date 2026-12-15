package pl.jldgroup.ember.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class AiModelsTest {

    @Test
    fun `an existing install without the setting stays on DeepSeek`() {
        assertEquals(AiProvider.DEEPSEEK, AiProvider.resolve(null, hasDeepSeekKey = { true }, hasAnthropicKey = { false }))
        assertEquals(AiProvider.DEEPSEEK, AiProvider.resolve(null, hasDeepSeekKey = { true }, hasAnthropicKey = { true }))
        assertEquals(AiProvider.DEEPSEEK, AiProvider.resolve(null, hasDeepSeekKey = { false }, hasAnthropicKey = { false }))
    }

    @Test
    fun `a lone Anthropic key selects Claude`() {
        assertEquals(AiProvider.ANTHROPIC, AiProvider.resolve(null, hasDeepSeekKey = { false }, hasAnthropicKey = { true }))
    }

    @Test
    fun `an explicit choice wins over keys`() {
        assertEquals(AiProvider.ANTHROPIC, AiProvider.resolve("anthropic", hasDeepSeekKey = { true }, hasAnthropicKey = { false }))
        assertEquals(AiProvider.DEEPSEEK, AiProvider.resolve("deepseek", hasDeepSeekKey = { false }, hasAnthropicKey = { true }))
    }

    @Test
    fun `Haiku is the default and survives unknown ids`() {
        assertEquals("claude-haiku-5-5", ClaudeModel.fromId(null).id)
        assertEquals(ClaudeModel.HAIKU, ClaudeModel.fromId("claude-gone"))
        assertEquals(ClaudeModel.OPUS, ClaudeModel.fromId("claude-opus-5-5"))
    }
}
