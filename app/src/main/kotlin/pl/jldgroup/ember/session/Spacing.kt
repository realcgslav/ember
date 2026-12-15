package pl.jldgroup.ember.session

/**
 * Decides the glue placed around dictated text so consecutive sessions never run together
 * and never double up. Pure functions of the surrounding characters, evaluated both when a
 * recording starts (what is left of the cursor) and when it finishes (what the transcript
 * ends with, plus what is right of the cursor).
 */
object Spacing {
    private const val OPENERS = "([{<„“«‚‹¿¡"
    private const val TERMINATORS = ".!?…"
    private const val CLOSERS = ",:;)]}»”’›"
    private const val NEUTRAL = "-–—/\\@#"   // mid-compound, never separated

    /** Glue inserted BEFORE dictated text, based on what sits left of the cursor. */
    fun leading(before: String): String {
        val last = before.lastOrNull() ?: return ""   // start of the field
        if (last.isWhitespace()) return ""            // already separated
        if (last in OPENERS || last in NEUTRAL) return ""
        if (last == '"' || last == '\'') {
            // ambiguous quote: opening if it follows a space or another opener
            val prev = before.dropLast(1).lastOrNull()
            return if (prev == null || prev.isWhitespace() || prev in OPENERS) "" else " "
        }
        if (last in TERMINATORS || last in CLOSERS) return " "
        return ". "                                   // glued straight onto a bare word
    }

    /** Glue appended AFTER dictated text, based on the transcript and what follows the cursor. */
    fun trailing(inserted: String, after: String): String {
        val last = inserted.trimEnd().lastOrNull() ?: return ""
        val roomAfter = after.firstOrNull()?.isWhitespace() ?: true   // end of field counts
        val alreadyPunctuated = last in TERMINATORS || last in CLOSERS ||
            last == '"' || last == '\''
        return when {
            alreadyPunctuated && roomAfter -> ""
            alreadyPunctuated -> " "
            roomAfter -> "."
            else -> ". "
        }
    }
}
