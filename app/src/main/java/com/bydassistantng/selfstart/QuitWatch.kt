package com.bydassistantng.selfstart

/**
 * For the power watch: when to ask the app to start because it was force-stopped. BYD's app switcher does that to an app that
 * is swiped away, and a force-stop also takes the app's accessibility entries out of Android's list, so neither Android nor the
 * next wake would start it again. The ignition-off kill, a crash and an update leave the entries and have their own way back.
 * Pure logic.
 */
internal class QuitWatch {
    private var lastLook = Long.MIN_VALUE / 2
    private var lastAsk = Long.MIN_VALUE / 2
    private var asks = 0

    /**
     * Takes one look when it is due (every [LOOK_EVERY_MS], and only while the car is on). [running] (does the app's process
     * exist) and [listed] (is its start-up service in Android's list) are asked only as far as the look needs them.
     *
     * @return true when the app should be asked to start now.
     */
    fun tick(now: Long, carOn: Boolean, running: () -> Boolean, listed: () -> Boolean): Boolean {
        if (!carOn || now - lastLook < LOOK_EVERY_MS) return false
        lastLook = now
        if (running()) {
            // Up: what was asked has worked once the entry is back, which the app does as it starts. Up without it is the option
            // being off (a watch that outlived it), which must not make the refused asks start over.
            if (asks > 0 && listed()) asks = 0
            return false
        }
        if (listed()) {
            asks = 0
            return false
        }
        if (asks >= MAX_ASKS || now - lastAsk < ASK_AGAIN_MS) return false
        asks++
        lastAsk = now
        return true
    }

    companion object {
        /** How often the app is looked for; a swiped-away app is back within about this and the time it takes to start. */
        const val LOOK_EVERY_MS = 5_000L

        /** A start that did not take is asked for again this much later, a few times, then left until something changes. */
        const val ASK_AGAIN_MS = 30_000L
        const val MAX_ASKS = 3
    }
}
