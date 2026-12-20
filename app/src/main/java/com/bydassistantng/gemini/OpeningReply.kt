package com.bydassistantng.gemini

import com.bydassistantng.audio.VoiceVolume

/**
 * What the assistant said when it opened a conversation itself (the greeting), whether it wants an answer, and how loud the
 * cabin is taken to be while it says it.
 */
object OpeningReply {
    /**
     * What stands in for the cabin monitor while an opening is spoken: the mic is shut from its start, so the monitor has
     * heard nothing by its first sound. The conversation's own first reading (in by then, though too late for the volume
     * step) or a recent one ([last]: dBFS, and when); with neither, a quiet cabin, never nothing, which would leave the
     * volume wherever it was. Null outside an opening.
     */
    fun cabinNoise(openingTurn: Boolean, last: Pair<Double, Long>?, nowMs: Long, freshMs: Long): Double? =
        if (!openingTurn) null else last?.takeIf { nowMs - it.second <= freshMs }?.first ?: VoiceVolume.QUIET_DBFS

    /**
     * Whether [spoken] (the transcript of what was said) ends in a question, which is the one sign that the driver is
     * being asked for something. Anything else is a statement, and the conversation is over once it has been heard.
     */
    fun asksSomething(spoken: String): Boolean {
        val last = spoken.trimEnd { it.isWhitespace() || it in CLOSERS }.lastOrNull() ?: return false
        return last == '?' || last == '؟'
    }

    private const val CLOSERS = "\"'”’)»…"
}
