package pl.jldgroup.ember.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.jldgroup.ember.settings.Prefs

class PromptsTest {

    @Test
    fun `language codes become names the model understands`() {
        assertEquals("English", Prompts.languageName("en"))
        assertEquals("Polish", Prompts.languageName(" pl "))
        assertEquals("Portuguese (Brazil)", Prompts.languageName("pt-BR"))
        assertEquals("język śląski", Prompts.languageName("język śląski"))
        assertEquals("English", Prompts.languageName(""))
    }

    @Test
    fun `the translation prompt names the language and leaves no placeholder`() {
        val prompt = Prompts.translate("de")
        assertTrue(prompt.contains("native German speaker"))
        assertFalse(prompt.contains('$'))
    }

    @Test
    fun `echoed tags are stripped and ordinary text is left alone`() {
        assertEquals("Cześć", Prompts.unwrap("<text>Cześć</text>\n"))
        assertEquals("a <text> b", Prompts.unwrap("a <text> b"))
    }

    @Test
    fun `an untouched or previously restored default moves to the new prompt`() {
        val legacy = """
            You are a text editor. You receive raw speech-to-text transcription and rewrite it as natural written text.
            Fix grammar, punctuation and obvious transcription mistakes. Remove filler words and false starts.
            Keep the meaning, tone and language of the original. Do not use em dashes or semicolons —
            prefer plain sentences with commas and periods. Output ONLY the rewritten text, nothing else.
        """.trimIndent()
        assertEquals(Prompts.MAGIC, Prefs.magicPromptOrDefault(null))
        assertEquals(Prompts.MAGIC, Prefs.magicPromptOrDefault(legacy))
        assertEquals("mój własny", Prefs.magicPromptOrDefault("mój własny"))
    }
}
