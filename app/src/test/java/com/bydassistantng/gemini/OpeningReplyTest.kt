package com.bydassistantng.gemini

import com.bydassistantng.audio.VoiceVolume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpeningReplyTest {
    @Test
    fun anOpeningAlwaysHasACabinReadingForItsFirstSound() {
        val late = -51.5 to 10_000L
        assertEquals(-51.5, OpeningReply.cabinNoise(true, late, nowMs = 11_000, freshMs = 60_000)!!, 0.0)
        // None, or only a stale one: taken as a quiet cabin, so the volume is set low rather than left as it was.
        assertEquals(VoiceVolume.QUIET_DBFS, OpeningReply.cabinNoise(true, null, nowMs = 11_000, freshMs = 60_000)!!, 0.0)
        assertEquals(VoiceVolume.QUIET_DBFS, OpeningReply.cabinNoise(true, late, nowMs = 80_000, freshMs = 60_000)!!, 0.0)
        // Outside an opening the monitor is the only source.
        assertNull(OpeningReply.cabinNoise(false, late, nowMs = 11_000, freshMs = 60_000))
    }

    @Test
    fun aGreetingThatEndsInAQuestionAsksSomething() {
        assertTrue(OpeningReply.asksSomething("Good morning! Where are we going today?"))
        assertTrue(OpeningReply.asksSomething("صباح الخير، إلى أين نذهب؟"))
    }

    @Test
    fun trailingSpaceAndQuotesDoNotHideTheQuestion() {
        assertTrue(OpeningReply.asksSomething("Where to? \n"))
        assertTrue(OpeningReply.asksSomething("Did you say \"home?\" "))
        assertTrue(OpeningReply.asksSomething("Shall we go (home?)"))
    }

    @Test
    fun aStatementAsksNothing() {
        assertFalse(OpeningReply.asksSomething("Good afternoon. It is 31 degrees outside."))
        assertFalse(OpeningReply.asksSomething("Good evening, it is 22 degrees outside!"))
    }

    @Test
    fun aQuestionBeforeTheEndIsNotTheEnd() {
        assertFalse(OpeningReply.asksSomething("Is it hot? It is 40 degrees outside."))
    }

    @Test
    fun nothingSaidAsksNothing() {
        assertFalse(OpeningReply.asksSomething(""))
        assertFalse(OpeningReply.asksSomething("   "))
    }
}
