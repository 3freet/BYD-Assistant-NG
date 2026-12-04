package com.bydassistantng.vehicle

import kotlinx.coroutines.delay

/**
 * Window, sunroof and sunshade **positions** are targets the car keeps after the part has moved there. Left in place, one
 * can move the part again later, with the car parked and locked (issue #8: a window reopening while charging, which only
 * a disconnection of the 12 V power stopped). BYD's own voice app clears each target by writing 255 ("no request") to the
 * same feature [AFTER_MS] after it, and so does this ([VehicleCommand.releaseValue]). Open, close, stop, half and tilt are
 * not targets, and BYD's app does not clear them.
 */
object TargetRelease {
    /** How long BYD's own app waits before it clears a target. */
    const val AFTER_MS = 300L

    /** The helper's command that clears every target this car's commands write; a command id never has a hyphen. */
    const val HELPER_COMMAND = "release-targets"

    /** What ends the note of a command that wrote a target, for the log and for [CommandAnswers]. */
    const val CLEARED_TAG = "[target cleared]"
    const val NOT_CLEARED_TAG = "[target NOT cleared]"

    private const val ATTEMPTS = 3
    private const val RETRY_MS = 100L

    /**
     * A target that no command writes any more but earlier versions did, so it is still cleared: the sunroof, which is not
     * operated now (see [SunroofTool]). [name] is what the car's own table calls [featureId], which is the number verified.
     */
    class Retired(val label: String, val deviceType: Int, val name: String, val featureId: Int, val clearWith: Int)

    val RETIRED = listOf(Retired("sunroof", 1001, "Bodywork.BODYWORK_MOON_ROOF_OPEN_PERCENT_SET", 1330642976, 255))

    /** What the car said to the target, and what it last said to the clearing where it did not take it (null: cleared). */
    class Sent(val result: VehicleDispatchResult, val notCleared: String?)

    /**
     * Writes [target] and, [AFTER_MS] later, [clearWith]. The clearing happens whatever became of the first write, a refusal,
     * an exception or a cancellation included: clearing a target that never arrived asks for nothing, while one left in the
     * car can move it later. Both writes are one call in the helper process, so nothing of the app can come between.
     */
    suspend fun writeThenClear(target: Int, clearWith: Int, write: (Int) -> VehicleDispatchResult): Sent {
        val written: VehicleDispatchResult
        var notCleared: String? = null
        try {
            written = write(target)
            delay(AFTER_MS)
        } finally {
            // Nothing thrown from here may hide what the first write threw.
            notCleared = runCatching { clear(clearWith, write) }.getOrElse { it.toString() }
        }
        return Sent(written, notCleared)
    }

    /**
     * Clears a target, trying a few times. @return null once the car has taken it, else what it last said. A refusal of the
     * device class is thrown on, for the caller to take the other way to the car (it means nothing was written).
     */
    fun clear(clearWith: Int, write: (Int) -> VehicleDispatchResult): String? {
        var last = ""
        repeat(ATTEMPTS) { attempt ->
            if (attempt > 0) Thread.sleep(RETRY_MS)
            val result = try {
                write(clearWith)
            } catch (e: Exception) {
                if (PermissionRefusal.missingPermission(e) != null) throw e
                VehicleDispatchResult.Failure(VehicleDispatchError.INVOCATION_FAILED, e.toString())
            }
            if (result is VehicleDispatchResult.Success) return null
            last = result.toString()
        }
        return last
    }

    /** The command's result with whether its target was cleared noted at the end; a failed command only notes a failed clearing. */
    fun annotate(result: VehicleDispatchResult, notCleared: String?): VehicleDispatchResult {
        val tag = if (notCleared == null) CLEARED_TAG else NOT_CLEARED_TAG
        return when (result) {
            is VehicleDispatchResult.Success -> result.copy(note = listOfNotNull(result.note, tag).joinToString(" "))
            is VehicleDispatchResult.Failure ->
                if (notCleared == null) result else result.copy(detail = listOfNotNull(result.detail, tag).joinToString(" "))
            is VehicleDispatchResult.Blocked -> result
        }
    }
}
