package pl.jldgroup.ember.session

import org.junit.Assert.assertEquals
import org.junit.Test

class SpacingTest {

    // ---------- leading: what goes in front of a new dictation ----------

    @Test fun `empty field needs no separator`() =
        assertEquals("", Spacing.leading(""))

    @Test fun `existing space is left alone`() =
        assertEquals("", Spacing.leading("Cześć "))

    @Test fun `newline counts as separation`() =
        assertEquals("", Spacing.leading("Cześć\n"))

    @Test fun `cursor glued to a bare word gets a period`() =
        assertEquals(". ", Spacing.leading("To jest tekst"))

    @Test fun `cursor after a period gets only a space`() =
        assertEquals(" ", Spacing.leading("To jest tekst."))

    @Test fun `cursor after a question mark gets only a space`() =
        assertEquals(" ", Spacing.leading("Naprawdę?"))

    @Test fun `cursor after a comma gets only a space`() =
        assertEquals(" ", Spacing.leading("Po pierwsze,"))

    @Test fun `opening bracket is not separated`() =
        assertEquals("", Spacing.leading("Uwaga ("))

    @Test fun `polish opening quote is not separated`() =
        assertEquals("", Spacing.leading("Powiedział „"))

    @Test fun `hyphen mid-compound is not separated`() =
        assertEquals("", Spacing.leading("biało-"))

    @Test fun `opening straight quote is not separated`() =
        assertEquals("", Spacing.leading("powiedział \""))

    @Test fun `closing straight quote is separated`() =
        assertEquals(" ", Spacing.leading("\"cześć\""))

    // ---------- trailing: what closes a finished dictation ----------

    @Test fun `unpunctuated end of field gets a period`() =
        assertEquals(".", Spacing.trailing("to jest tekst", ""))

    @Test fun `unpunctuated mid-field gets period and space`() =
        assertEquals(". ", Spacing.trailing("to jest tekst", "reszta"))

    @Test fun `existing punctuation at end of field is left alone`() =
        assertEquals("", Spacing.trailing("to jest tekst.", ""))

    @Test fun `existing punctuation mid-field only gets a space`() =
        assertEquals(" ", Spacing.trailing("to jest tekst.", "reszta"))

    @Test fun `question mark is respected`() =
        assertEquals("", Spacing.trailing("Naprawdę?", ""))

    @Test fun `trailing whitespace in transcript is ignored`() =
        assertEquals("", Spacing.trailing("Gotowe.  ", ""))

    @Test fun `space already following the cursor is not doubled`() =
        assertEquals("", Spacing.trailing("Gotowe.", " reszta"))

    @Test fun `blank transcript produces nothing`() =
        assertEquals("", Spacing.trailing("   ", ""))

    // ---------- the round trip the user actually hits ----------

    @Test fun `two dictations in a row read as separate sentences`() {
        var field = ""
        // first dictation
        field += Spacing.leading(field) + "pierwsze zdanie"
        field += Spacing.trailing("pierwsze zdanie", "")
        // second dictation
        field += Spacing.leading(field) + "drugie zdanie"
        field += Spacing.trailing("drugie zdanie", "")
        assertEquals("pierwsze zdanie. drugie zdanie.", field)
    }

    @Test fun `dictation after the user deleted the closing period still separates`() {
        var field = "pierwsze zdanie"   // user backspaced the period away
        field += Spacing.leading(field) + "drugie zdanie"
        assertEquals("pierwsze zdanie. drugie zdanie", field)
    }
}
