package com.bydassistantng.selfstart

import org.junit.Assert.assertEquals
import org.junit.Test

/** When the power watch asks for the app because it was force-stopped: gone, and its entry gone with it. */
class QuitWatchTest {
    private val watch = QuitWatch()
    private var now = 0L
    private var running = true
    private var listed = true
    private var carOn = true
    private var runningAsked = 0
    private var listedAsked = 0

    /** One reading a second apart for [seconds], as the second each ask fell due. */
    private fun asks(seconds: Int): List<Long> = (1..seconds).mapNotNull {
        now += 1_000
        if (watch.tick(now, carOn, { runningAsked++; running }, { listedAsked++; listed })) now / 1_000 else null
    }

    @Test
    fun nothingWhileTheAppRunsAndNothingIsAskedAboutItsEntry() {
        assertEquals(emptyList<Long>(), asks(120))
        assertEquals(0, listedAsked)
    }

    @Test
    fun theAppIsOnlyLookedForEveryFiveSeconds() {
        asks(60)
        assertEquals(12, runningAsked)
    }

    @Test
    fun aForceStopIsAskedAboutAtTheFirstLookAndAgainAfterThirtySecondsThreeTimesInAll() {
        running = false
        listed = false
        assertEquals(listOf(1L, 31L, 61L), asks(180))
    }

    @Test
    fun theIgnitionOffKillACrashAndAnUpdateAreLeftToTheirOwnWayBack() {
        running = false
        listed = true
        assertEquals(emptyList<Long>(), asks(120))
    }

    @Test
    fun nothingIsAskedWhileTheCarIsOff() {
        running = false
        listed = false
        carOn = false
        assertEquals(emptyList<Long>(), asks(60))
        carOn = true
        assertEquals(listOf(61L), asks(5))
    }

    @Test
    fun whenTheEntryIsBackTheAsksStartOver() {
        running = false
        listed = false
        assertEquals(listOf(1L, 31L, 61L), asks(120))
        running = true
        listed = true
        asks(10)
        running = false
        listed = false
        assertEquals(1, asks(10).size)
    }

    @Test
    fun anAppRunningWithoutItsEntryDoesNotMakeTheRefusedAsksStartOver() {
        // The option is off but the watch outlived it: the app is asked for, runs for a while without an entry, then is gone.
        running = false
        listed = false
        assertEquals(listOf(1L, 31L, 61L), asks(120))
        running = true
        asks(30)
        running = false
        assertEquals(emptyList<Long>(), asks(120))
    }
}
