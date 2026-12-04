package com.bydassistantng.vehicle

/**
 * What the model is told when a command was accepted. The car's own notes are for the log ("HAL returned 0" means
 * the setter was accepted, nothing more), and the model reads them as "did not work" and tries again, so an answer
 * that cannot be checked says what to do next. A confirmed one is left as it is: the car reported the new value.
 */
internal object CommandAnswers {
    const val REPEAT_NOTE = "Already sent a moment ago; it is in effect or on its way. Do not send it again; tell the user it was sent."

    const val UNCHECKED_NOTE =
        "Sent to the car. This control gives no confirmation, so it cannot be checked. Do not send it again; tell the user it was sent."

    private const val SERVICE_ACCEPTED_NOTE = "Done: the service accepted it. Do not send it again; tell the user it is done."

    /** Added where a window's, the sunroof's or the sunshade's target could not be cleared (see [TargetRelease]). */
    const val NOT_CLEARED_NOTE =
        "Warning: the car did not accept clearing the request afterwards, so the part may move by itself later. " +
            "Tell the user to check it when they leave the car."

    private val underWay = Regex("""under way: now at (-?\d+), heading for (-?\d+)""")

    fun forModel(rawNote: String?): String? {
        // Whether a target was cleared is for the log; the model only hears of it when it was not.
        if (rawNote != null && rawNote.endsWith(TargetRelease.NOT_CLEARED_TAG)) {
            return "${said(rawNote.removeSuffix(TargetRelease.NOT_CLEARED_TAG).trimEnd())} $NOT_CLEARED_NOTE"
        }
        return said(rawNote?.removeSuffix(TargetRelease.CLEARED_TAG)?.trimEnd())
    }

    private fun said(rawNote: String?): String? {
        // The log shows which way the note came; the model is not told.
        val note = rawNote?.removeSuffix(NativeAnswer.NATIVE_TAG)
        if (note.isNullOrBlank()) return UNCHECKED_NOTE
        underWay.find(note)?.let { m ->
            return "On its way: now at ${m.groupValues[1]}, heading for ${m.groupValues[2]}. " +
                "Do not send it again; tell the user it is moving."
        }
        return when {
            note.startsWith("HAL returned") || note.startsWith("sent, but") -> UNCHECKED_NOTE
            note.startsWith("the service accepted") -> SERVICE_ACCEPTED_NOTE
            else -> note
        }
    }
}
