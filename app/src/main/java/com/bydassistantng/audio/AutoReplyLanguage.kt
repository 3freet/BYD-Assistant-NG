package com.bydassistantng.audio

import com.bydassistantng.data.AssistantLanguage
import java.util.Locale

/**
 * What language the on-device voice should read a reply in when the reply language is Auto. The language is only known
 * once Gemini has answered, so it is taken from the reply: Arabic and Cyrillic letters settle it, while Polish and
 * Indonesian, written in Latin letters like English, are told by their own letters and everyday words. A reply that shows
 * neither (a name, an "OK") is read in the app's language when that is one of the two and nothing in it is plainly English.
 */
object AutoReplyLanguage {
    private val ARABIC = '\u0600'..'\u06FF'
    private val CYRILLIC = '\u0400'..'\u04FF'
    private val NOT_A_WORD = Regex("[^\\p{L}']+")

    // "ó" is left out: Spanish and many names have it.
    private const val POLISH_LETTERS = "ąćęłńśźż"
    private val POLISH_WORDS = setOf(
        "nie", "się", "jest", "już", "teraz", "dla", "czy", "masz", "dobrze", "gotowe", "nawigacja",
        "otwieram", "zamykam", "włączam", "wyłączam", "ustawiam", "puszczam", "uruchamiam",
    )
    // Not "di", "ke" or "yang", however common: street and people's names have them ("Piazza di Spagna", "Yang").
    private val INDONESIAN_WORDS = setOf(
        "saya", "anda", "kamu", "sudah", "telah", "tidak", "untuk", "dengan", "sedang", "sekarang", "baik", "selesai",
        "membuka", "memutar", "menyalakan", "mematikan", "dinyalakan", "dimatikan", "navigasi", "jendela", "suhu", "derajat",
    )

    // Not "the" or "you": song and band names carry them into replies in every language.
    private val ENGLISH_WORDS = setOf("is", "are", "have", "has", "will", "it's", "i'm", "i've", "i'll", "can't", "don't", "isn't")

    /** Never [AssistantLanguage.AUTO]. [appLanguage] is the language code of the app's screens ("pl", "in", "en"...). */
    fun of(text: String, appLanguage: String): AssistantLanguage {
        if (text.any { it in ARABIC }) return AssistantLanguage.ARABIC
        if (text.any { it in CYRILLIC }) return AssistantLanguage.RUSSIAN
        val words = text.lowercase(Locale.ROOT).replace('\u2019', '\'').split(NOT_A_WORD).filter { it.isNotEmpty() }
        // One word with Polish letters may be a place or a person in a reply of another language; two are not.
        if (words.any { it in POLISH_WORDS } || words.count { word -> word.any { it in POLISH_LETTERS } } >= 2) {
            return AssistantLanguage.POLISH
        }
        if (words.any { it in INDONESIAN_WORDS }) return AssistantLanguage.INDONESIAN
        if (words.none { it in ENGLISH_WORDS }) {
            when (appLanguage) {
                "pl" -> return AssistantLanguage.POLISH
                // Android reports Indonesian as "in" (its legacy code); "id" is the current one.
                "in", "id" -> return AssistantLanguage.INDONESIAN
            }
        }
        return AssistantLanguage.ENGLISH
    }
}
