package pl.jldgroup.ember.settings

import java.util.Locale

/**
 * Languages Scribe accepts, with the exact codes the API wants. ElevenLabs uses ISO 639-3
 * three-letter codes, so "pl" is silently wrong where "pol" is right — which is why this is
 * a fixed list and not a text field.
 */
data class SpeechLanguage(val code: String, val english: String, val polish: String) {
    /** The interface ships in English and Polish, so two names cover every reader. */
    fun label(locale: Locale): String = if (locale.language == "pl") polish else english
}

object SpeechLanguages {

    val all: List<SpeechLanguage> = listOf(
        SpeechLanguage("afr", "Afrikaans", "Afrykanerski"),
        SpeechLanguage("amh", "Amharic", "Amharski"),
        SpeechLanguage("eng", "English", "Angielski"),
        SpeechLanguage("ara", "Arabic", "Arabski"),
        SpeechLanguage("asm", "Assamese", "Asamski"),
        SpeechLanguage("ast", "Asturian", "Asturyjski"),
        SpeechLanguage("aze", "Azerbaijani", "Azerbejdżański"),
        SpeechLanguage("ben", "Bengali", "Bengalski"),
        SpeechLanguage("bel", "Belarusian", "Białoruski"),
        SpeechLanguage("mya", "Burmese", "Birmański"),
        SpeechLanguage("bos", "Bosnian", "Bośniacki"),
        SpeechLanguage("bul", "Bulgarian", "Bułgarski"),
        SpeechLanguage("nya", "Chichewa", "Chichewa"),
        SpeechLanguage("hrv", "Croatian", "Chorwacki"),
        SpeechLanguage("ces", "Czech", "Czeski"),
        SpeechLanguage("dan", "Danish", "Duński"),
        SpeechLanguage("est", "Estonian", "Estoński"),
        SpeechLanguage("fil", "Filipino", "Filipiński"),
        SpeechLanguage("fin", "Finnish", "Fiński"),
        SpeechLanguage("fra", "French", "Francuski"),
        SpeechLanguage("ful", "Fula", "Fulani"),
        SpeechLanguage("glg", "Galician", "Galicyjski"),
        SpeechLanguage("lug", "Ganda", "Ganda"),
        SpeechLanguage("ell", "Greek", "Grecki"),
        SpeechLanguage("kat", "Georgian", "Gruziński"),
        SpeechLanguage("guj", "Gujarati", "Gudżarati"),
        SpeechLanguage("hau", "Hausa", "Hausa"),
        SpeechLanguage("heb", "Hebrew", "Hebrajski"),
        SpeechLanguage("hin", "Hindi", "Hindi"),
        SpeechLanguage("spa", "Spanish", "Hiszpański"),
        SpeechLanguage("ibo", "Igbo", "Igbo"),
        SpeechLanguage("ind", "Indonesian", "Indonezyjski"),
        SpeechLanguage("gle", "Irish", "Irlandzki"),
        SpeechLanguage("isl", "Icelandic", "Islandzki"),
        SpeechLanguage("jpn", "Japanese", "Japoński"),
        SpeechLanguage("jav", "Javanese", "Jawajski"),
        SpeechLanguage("yor", "Yoruba", "Joruba"),
        SpeechLanguage("kan", "Kannada", "Kannada"),
        SpeechLanguage("yue", "Cantonese", "Kantoński"),
        SpeechLanguage("cat", "Catalan", "Kataloński"),
        SpeechLanguage("kaz", "Kazakh", "Kazachski"),
        SpeechLanguage("khm", "Khmer", "Khmerski"),
        SpeechLanguage("kir", "Kyrgyz", "Kirgiski"),
        SpeechLanguage("kor", "Korean", "Koreański"),
        SpeechLanguage("kur", "Kurdish", "Kurdyjski"),
        SpeechLanguage("lao", "Lao", "Laotański"),
        SpeechLanguage("lit", "Lithuanian", "Litewski"),
        SpeechLanguage("ltz", "Luxembourgish", "Luksemburski"),
        SpeechLanguage("mkd", "Macedonian", "Macedoński"),
        SpeechLanguage("mal", "Malayalam", "Malajalam"),
        SpeechLanguage("msa", "Malay", "Malajski"),
        SpeechLanguage("mlt", "Maltese", "Maltański"),
        SpeechLanguage("cmn", "Mandarin Chinese", "Mandaryński"),
        SpeechLanguage("mri", "Māori", "Maoryski"),
        SpeechLanguage("mar", "Marathi", "Marathi"),
        SpeechLanguage("mon", "Mongolian", "Mongolski"),
        SpeechLanguage("nep", "Nepali", "Nepalski"),
        SpeechLanguage("nld", "Dutch", "Niderlandzki"),
        SpeechLanguage("deu", "German", "Niemiecki"),
        SpeechLanguage("nor", "Norwegian", "Norweski"),
        SpeechLanguage("oci", "Occitan", "Oksytański"),
        SpeechLanguage("ori", "Odia", "Orija"),
        SpeechLanguage("hye", "Armenian", "Ormiański"),
        SpeechLanguage("pus", "Pashto", "Paszto"),
        SpeechLanguage("pan", "Punjabi", "Pendżabski"),
        SpeechLanguage("fas", "Persian", "Perski"),
        SpeechLanguage("pol", "Polish", "Polski"),
        SpeechLanguage("por", "Portuguese", "Portugalski"),
        SpeechLanguage("rus", "Russian", "Rosyjski"),
        SpeechLanguage("ron", "Romanian", "Rumuński"),
        SpeechLanguage("srp", "Serbian", "Serbski"),
        SpeechLanguage("snd", "Sindhi", "Sindhi"),
        SpeechLanguage("slk", "Slovak", "Słowacki"),
        SpeechLanguage("slv", "Slovenian", "Słoweński"),
        SpeechLanguage("som", "Somali", "Somalijski"),
        SpeechLanguage("nso", "Northern Sotho", "Sotho północny"),
        SpeechLanguage("sna", "Shona", "Shona"),
        SpeechLanguage("swa", "Swahili", "Suahili"),
        SpeechLanguage("swe", "Swedish", "Szwedzki"),
        SpeechLanguage("tgk", "Tajik", "Tadżycki"),
        SpeechLanguage("tha", "Thai", "Tajski"),
        SpeechLanguage("tam", "Tamil", "Tamilski"),
        SpeechLanguage("tel", "Telugu", "Telugu"),
        SpeechLanguage("tur", "Turkish", "Turecki"),
        SpeechLanguage("ukr", "Ukrainian", "Ukraiński"),
        SpeechLanguage("urd", "Urdu", "Urdu"),
        SpeechLanguage("uzb", "Uzbek", "Uzbecki"),
        SpeechLanguage("cym", "Welsh", "Walijski"),
        SpeechLanguage("hun", "Hungarian", "Węgierski"),
        SpeechLanguage("vie", "Vietnamese", "Wietnamski"),
        SpeechLanguage("ita", "Italian", "Włoski"),
        SpeechLanguage("wol", "Wolof", "Wolof"),
        SpeechLanguage("xho", "Xhosa", "Xhosa"),
        SpeechLanguage("zul", "Zulu", "Zulu"),
        SpeechLanguage("lav", "Latvian", "Łotewski"),
    )

    /** Two-letter codes people reach for first, mapped onto what the API actually accepts. */
    private val legacyTwoLetter = mapOf(
        "pl" to "pol", "en" to "eng", "de" to "deu", "es" to "spa", "fr" to "fra",
        "it" to "ita", "pt" to "por", "nl" to "nld", "uk" to "ukr", "cs" to "ces",
        "ru" to "rus", "sk" to "slk", "sv" to "swe", "da" to "dan", "no" to "nor",
        "fi" to "fin", "hu" to "hun", "ro" to "ron", "bg" to "bul", "hr" to "hrv",
        "el" to "ell", "tr" to "tur", "ja" to "jpn", "ko" to "kor", "zh" to "cmn",
        "ar" to "ara", "he" to "heb", "hi" to "hin", "vi" to "vie", "id" to "ind",
        "lt" to "lit", "lv" to "lav", "et" to "est", "sl" to "slv", "sr" to "srp",
        "ca" to "cat", "fa" to "fas", "th" to "tha", "ms" to "msa",
    )

    /** Null for a blank code, which means auto-detect. */
    fun labelOf(code: String, locale: Locale): String? = when {
        code.isBlank() -> null
        else -> all.firstOrNull { it.code == code }?.label(locale) ?: code
    }

    /** Repairs codes saved before the list existed; unknown values fall back to auto-detect. */
    fun normalize(code: String): String {
        val trimmed = code.trim().lowercase()
        if (trimmed.isBlank()) return ""
        if (all.any { it.code == trimmed }) return trimmed
        return legacyTwoLetter[trimmed] ?: ""
    }
}
