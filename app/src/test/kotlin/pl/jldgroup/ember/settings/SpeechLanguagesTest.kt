package pl.jldgroup.ember.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class SpeechLanguagesTest {

    @Test fun `three letter code passes through`() =
        assertEquals("pol", SpeechLanguages.normalize("pol"))

    @Test fun `two letter code is repaired`() =
        assertEquals("pol", SpeechLanguages.normalize("pl"))

    @Test fun `english two letter code is repaired`() =
        assertEquals("eng", SpeechLanguages.normalize("en"))

    @Test fun `case and whitespace are tolerated`() =
        assertEquals("deu", SpeechLanguages.normalize("  DE "))

    @Test fun `empty means auto-detect`() =
        assertEquals("", SpeechLanguages.normalize(""))

    @Test fun `nonsense falls back to auto-detect rather than failing the request`() =
        assertEquals("", SpeechLanguages.normalize("klingon"))

    @Test fun `label follows the interface language`() {
        assertEquals("Polish", SpeechLanguages.labelOf("pol", Locale.ENGLISH))
        assertEquals("Polski", SpeechLanguages.labelOf("pol", Locale.forLanguageTag("pl")))
    }

    @Test fun `any other interface language gets english names`() =
        assertEquals("German", SpeechLanguages.labelOf("deu", Locale.GERMAN))

    @Test fun `blank code has no label, the caller shows auto-detect`() =
        assertNull(SpeechLanguages.labelOf("", Locale.ENGLISH))

    @Test fun `every legacy mapping points at a real language`() {
        val codes = SpeechLanguages.all.map { it.code }.toSet()
        val mapped = listOf("pl", "en", "de", "es", "fr", "it", "pt", "nl", "uk", "cs", "ru", "zh")
            .map { SpeechLanguages.normalize(it) }
        mapped.forEach { assertTrue("$it is not a supported code", it in codes) }
    }

    @Test fun `codes are unique`() {
        val codes = SpeechLanguages.all.map { it.code }
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test fun `every code is three letters`() {
        SpeechLanguages.all.forEach {
            assertEquals("${it.english} has a malformed code", 3, it.code.length)
        }
    }
}
