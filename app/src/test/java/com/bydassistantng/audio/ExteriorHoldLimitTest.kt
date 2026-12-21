package com.bydassistantng.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How long the helper that holds the exterior speaker's switch may keep a route on: a minute, or what the app asked for within a hard limit. */
class ExteriorHoldLimitTest {
    private val onSince = 1_000_000L

    private fun check(afterMs: Long, maxOnMs: Long, heartbeatAgoMs: Long = 100): ExteriorSpeakerGuard.Reason? =
        ExteriorSpeakerGuard.mustSwitchOff(on = true, nowMs = onSince + afterMs, onSinceMs = onSince, lastHeartbeatMs = onSince + afterMs - heartbeatAgoMs, maxOnMs = maxOnMs)

    @Test
    fun aRouteOpenedForLongerIsNotCutAtTheDefaultMinute() {
        assertNull(check(afterMs = ExteriorSpeakerGuard.MAX_ON_MS + 1, maxOnMs = 330_000L))
    }

    @Test
    fun itIsCutWhenTheTimeItWasOpenedForIsUp() {
        assertNull(check(afterMs = 330_000L, maxOnMs = 330_000L))
        assertEquals(ExteriorSpeakerGuard.Reason.TOO_LONG, check(afterMs = 330_001L, maxOnMs = 330_000L))
    }

    @Test
    fun aMissingHeartbeatStillCutsALongRoute() {
        assertEquals(
            ExteriorSpeakerGuard.Reason.NO_HEARTBEAT,
            check(afterMs = 120_000L, maxOnMs = 330_000L, heartbeatAgoMs = ExteriorSpeakerGuard.HEARTBEAT_TIMEOUT_MS + 1),
        )
    }

    @Test
    fun theSwitchOnLineCarriesTheTimeAskedForInSeconds() {
        assertEquals("on", OnCommand.format(media = false))
        assertEquals("on media", OnCommand.format(media = true))
        assertEquals("on media 65", OnCommand.format(media = true, maxOnMs = 65_000L))
        assertEquals("on 65", OnCommand.format(media = false, maxOnMs = 64_001L))
    }

    @Test
    fun theLinesWithoutATimeKeepTheDefaultMinute() {
        assertEquals(OnCommand.Parsed(media = false, maxOnMs = ExteriorSpeakerGuard.MAX_ON_MS), OnCommand.parse("on"))
        assertEquals(OnCommand.Parsed(media = true, maxOnMs = ExteriorSpeakerGuard.MAX_ON_MS), OnCommand.parse("on media"))
    }

    @Test
    fun aTimeIsReadInSecondsAndSpacesDoNotMatter() {
        assertEquals(OnCommand.Parsed(media = true, maxOnMs = 65_000L), OnCommand.parse("on media 65"))
        assertEquals(OnCommand.Parsed(media = false, maxOnMs = 330_000L), OnCommand.parse("  on   330 "))
        assertEquals(OnCommand.Parsed(media = false, maxOnMs = 10_000L), OnCommand.parse("on 10"))
    }

    @Test
    fun noTimeAskedForIsLongerThanTheHardLimit() {
        assertEquals(ExteriorSpeakerGuard.LONGEST_ON_MS, OnCommand.parse("on media 99999999")!!.maxOnMs)
        assertEquals(ExteriorSpeakerGuard.LONGEST_ON_MS, OnCommand.parse("on ${ExteriorSpeakerGuard.LONGEST_ON_MS / 1_000L + 1}")!!.maxOnMs)
    }

    @Test
    fun whatIsNotASwitchOnLineIsRefused() {
        for (line in listOf("on media x", "on 0", "on -5", "on media 5 6", "onn", "on media media", "media", "hold", "off", "reset", "", "on 99999999999999999999")) {
            assertNull("'$line'", OnCommand.parse(line))
        }
    }

    @Test
    fun everyBroadcastLimitFitsUnderTheHardLimitAndSurvivesTheLine() {
        for (limit in BroadcastTimeLimit.entries) {
            assertTrue("$limit", limit.holdMs <= ExteriorSpeakerGuard.LONGEST_ON_MS)
            assertEquals("$limit", limit.holdMs, OnCommand.parse(OnCommand.format(media = true, maxOnMs = limit.holdMs))!!.maxOnMs)
        }
    }
}
