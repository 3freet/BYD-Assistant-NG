package com.bydassistantng.selfstart

/**
 * For the power watch, which runs on while the car's ignition-off kill stops the app: when to ask the app to start again.
 * A wake is the power coming on, or the head unit having slept (the clock that counts sleep ran ahead of the one that does
 * not). After one it looks three times, the first only while the power reads on. Pure logic.
 */
internal class WakeWatch {
    private var lastElapsed = -1L
    private var lastUptime = 0L
    private var wasOn: Boolean? = null
    private var wokeAt = -1L
    private var next = 0

    /**
     * Takes one reading: [elapsed] counts deep sleep, [uptime] does not, [level] is the car's power level (null when it cannot
     * be read).
     *
     * @return the number of the look that is due now (0, 1 or 2), or null.
     */
    fun tick(elapsed: Long, uptime: Long, level: Int?): Int? {
        val known = level != null && level in POWER_OFF..POWER_HIGHEST
        val on = known && level != POWER_OFF
        var woke = lastElapsed >= 0 && (elapsed - lastElapsed) - (uptime - lastUptime) > SLEPT_MS
        if (known) {
            if (wasOn == false && on) woke = true
            wasOn = on
        }
        lastElapsed = elapsed
        lastUptime = uptime
        if (woke) {
            wokeAt = elapsed
            next = 0
        }
        if (wokeAt < 0 || next >= LOOKS_AFTER_MS.size || elapsed - wokeAt < LOOKS_AFTER_MS[next]) return null
        val look = next++
        // The later looks also count when the power cannot be read; the first one waits for it to read on.
        return if (on || (look > 0 && !known)) look else null
    }

    companion object {
        val LOOKS_AFTER_MS = longArrayOf(3_000, 15_000, 60_000)
        const val SLEPT_MS = 5_000L

        /** `BODYWORK_POWER_LEVEL`: 0 off, 1 accessory, 2 on, 3 ready, 4 ready while remotely started. Anything else is no reading. */
        const val POWER_OFF = 0
        const val POWER_HIGHEST = 4
    }
}
