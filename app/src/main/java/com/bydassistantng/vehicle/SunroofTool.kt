package com.bydassistantng.vehicle

import com.bydassistantng.gemini.GeminiFunctionDeclaration
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * The sunroof is not operated, for safety: no command writes to it. A function by that name is still declared, so that a
 * request for it gets this answer instead of the model reaching for something else, such as the sunshade or a window.
 */
object SunroofTool {
    const val FUNCTION_NAME = "sunroof"

    val declaration = GeminiFunctionDeclaration(
        name = FUNCTION_NAME,
        description = "The sunroof (the glass roof) cannot be operated: for safety reasons it is not supported. Call this " +
            "for any request to open, close, tilt, move or set the sunroof, and tell the user what it answers. Never move " +
            "the sunshade or a window instead. The sunshade, the blind under the glass, has its own function.",
    )

    /** What every request for the sunroof gets, whether vehicle control is on or off. */
    fun answer(): JsonObject = buildJsonObject {
        put("status", "blocked")
        put("reason", "For safety reasons the sunroof cannot be operated and is not supported. Tell the user exactly that, " +
            "and do nothing else for this request.")
    }
}
