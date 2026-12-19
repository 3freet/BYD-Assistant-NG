package com.bydassistantng.selfstart

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** When the power watch asks the app to start: after the car comes on, and only then. */
class WakeWatchTest {
    private val watch = WakeWatch()
    private var elapsed = 0L
    private var uptime = 0L

    /** One reading a second later, after [slept] ms of deep sleep in between. */
    private fun tick(level: Int?, slept: Long = 0): Int? {
        elapsed += 1_000 + slept
        uptime += 1_000
        return watch.tick(elapsed, uptime, level)
    }

    /** The looks that fall due over [seconds] readings of [level], as the second each one fell due and its number. */
    private fun looks(level: Int?, seconds: Int): List<Pair<Long, Int>> =
        (1..seconds).mapNotNull { tick(level)?.let { look -> elapsed / 1_000 to look } }

    @Test
    fun nothingWhileTheCarStaysAsItIs() {
        assertEquals(emptyList<Pair<Long, Int>>(), looks(2, 120))
        val off = WakeWatch()
        assertEquals(0, (1..120).count { off.tick(it * 1_000L, it * 1_000L, 0) != null })
    }

    @Test
    fun theCarComingOnIsLookedAtAfterThreeFifteenAndSixtySeconds() {
        assertNull(tick(0))
        // On at 2 s, so the looks fall due at 5, 17 and 62 s.
        assertEquals(listOf(5L to 0, 17L to 1, 62L to 2), looks(2, 90))
    }

    @Test
    fun theFirstLookWaitsForTheCarToReadOn() {
        tick(0)
        tick(2)
        assertEquals(emptyList<Pair<Long, Int>>(), looks(0, 30))
        // On again later: a wake of its own.
        assertEquals(listOf(36L to 0, 48L to 1, 93L to 2), looks(2, 70))
    }

    @Test
    fun aLaterLookAlsoCountsWhenThePowerCannotBeRead() {
        tick(0)
        tick(2)
        assertEquals(listOf(17L to 1, 62L to 2), looks(null, 70))
    }

    @Test
    fun aSleepTheWatchCouldNotSeeThroughIsAWakeToo() {
        tick(2)
        assertNull(tick(2, slept = 3_600_000))
        assertEquals(listOf(3_605L to 0), looks(2, 3))
    }

    @Test
    fun theUnitsShortWakesWhileTheCarIsOffAskForNothing() {
        tick(0)
        repeat(5) {
            assertNull(tick(0, slept = 250_000))
            assertNull(tick(0))
        }
    }

    @Test
    fun aValueOutsideTheCarsLevelsIsNoReading() {
        tick(0)
        // 255 is "invalid"; it is neither on nor a change.
        assertNull(tick(255))
        assertNull(tick(-10011))
        assertEquals(listOf(7L to 0), looks(1, 4))
    }
}
