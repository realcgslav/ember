package pl.jldgroup.ember.settings

/** Shortlist offered on a long press of the auto-translate chip. */
enum class TargetLanguage(val code: String, val label: String) {
    EN("en", "English"),
    PL("pl", "Polski"),
    DE("de", "Deutsch"),
    ES("es", "Español"),
    FR("fr", "Français"),
    IT("it", "Italiano"),
    PT("pt", "Português"),
    NL("nl", "Nederlands"),
    UK("uk", "Українська"),
    CS("cs", "Čeština"),
}
