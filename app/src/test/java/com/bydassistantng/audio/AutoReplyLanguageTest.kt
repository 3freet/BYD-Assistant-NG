package com.bydassistantng.audio

import com.bydassistantng.data.AssistantLanguage.ARABIC
import com.bydassistantng.data.AssistantLanguage.ENGLISH
import com.bydassistantng.data.AssistantLanguage.INDONESIAN
import com.bydassistantng.data.AssistantLanguage.POLISH
import com.bydassistantng.data.AssistantLanguage.RUSSIAN
import org.junit.Assert.assertEquals
import org.junit.Test

class AutoReplyLanguageTest {
    private fun of(text: String, app: String = "en") = AutoReplyLanguage.of(text, app)

    @Test
    fun arabicAndCyrillicLettersSettleIt() {
        assertEquals(ARABIC, of("فتحت النافذة", app = "pl"))
        assertEquals(RUSSIAN, of("Открываю окно.", app = "in"))
    }

    @Test
    fun polishIsToldByItsLettersAndWordsWhateverTheAppSpeaks() {
        assertEquals(POLISH, of("Włączam klimatyzację na dwadzieścia stopni."))
        assertEquals(POLISH, of("Temperatura wynosi dwadzieścia osiem stopni, świeci słońce."))
        assertEquals(POLISH, of("Na zewnątrz jest 28 stopni."))
        assertEquals(POLISH, of("Gotowe."))
        assertEquals(POLISH, of("Puszczam The Beatles."))
    }

    @Test
    fun indonesianIsToldByItsWordsWhateverTheAppSpeaks() {
        assertEquals(INDONESIAN, of("Baik, saya sudah membuka jendela."))
        assertEquals(INDONESIAN, of("Suhu di luar 28 derajat."))
        assertEquals(INDONESIAN, of("Navigasi ke bandara dimulai."))
    }

    @Test
    fun englishStaysEnglishEvenInAPolishOrIndonesianApp() {
        assertEquals(ENGLISH, of("It's 28 degrees outside.", app = "pl"))
        assertEquals(ENGLISH, of("I’ve opened the window.", app = "pl"))
        assertEquals(ENGLISH, of("The A/C is on.", app = "in"))
        // A name from another language in an English reply does not change the voice.
        assertEquals(ENGLISH, of("Navigating to Łódź."))
        assertEquals(ENGLISH, of("Navigating to Piazza di Spagna."))
        assertEquals(ENGLISH, of("Navigating to Yang Street."))
    }

    @Test
    fun aReplyThatShowsNothingFollowsTheAppsLanguage() {
        assertEquals(POLISH, of("OK, Spotify.", app = "pl"))
        assertEquals(INDONESIAN, of("OK, Spotify.", app = "in"))
        assertEquals(INDONESIAN, of("OK, Spotify.", app = "id"))
        assertEquals(ENGLISH, of("OK, Spotify.", app = "en"))
        assertEquals(ENGLISH, of("OK, Spotify.", app = "ru"))
        assertEquals(ENGLISH, of("28 °C", app = "ar"))
    }
}
