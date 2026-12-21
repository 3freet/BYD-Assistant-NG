package com.bydassistantng.audio

/**
 * Where the music goes while a live broadcast is on. The car sends the whole music stream out of the exterior speaker on its fast route, so the
 * choice is also a choice of route.
 */
enum class MusicMode(val word: String) {
    /** The fast route, with the music stopped first (the default): the voice has the exterior speaker to itself. */
    PAUSED("paused"),

    /** The fast route, with the music going out of the car along with the voice. */
    OUTSIDE("outside"),

    /** The slow navigation route, which leaves the music playing in the cabin: nothing of it is heard outside. */
    INSIDE("inside"),
    ;

    companion object {
        val DEFAULT = PAUSED

        fun from(word: String?): MusicMode? = entries.find { it.word == word }

        /** The choice as it was saved: the word when there is one, else what the older music-outside setting said. */
        fun fromSaved(word: String?, musicOutsideBefore: Boolean?): MusicMode =
            from(word) ?: if (musicOutsideBefore == true) OUTSIDE else DEFAULT
    }
}

/**
 * How long a live broadcast may go on before it ends by itself: the driver's choice, a minute unless changed. The helper that holds the
 * exterior speaker's switch has a ceiling of its own, asked for with the route and a little above the limit ([holdMs]), so that the broadcast
 * ends in the app's way (with its tone and its words) before the helper would switch the route off, and a helper never holds a route longer
 * than it was asked to.
 */
enum class BroadcastTimeLimit(val word: String, val seconds: Int) {
    ONE_MINUTE("1m", 60),
    TWO_MINUTES("2m", 120),
    FIVE_MINUTES("5m", 300),
    TEN_MINUTES("10m", 600),
    THIRTY_MINUTES("30m", 1_800),
    ;

    val millis: Long get() = seconds * 1_000L

    /** What the helper is told it may hold the route for: the limit and a margin, so that the app ends the broadcast first. */
    val holdMs: Long get() = millis + ROUTE_MARGIN_MS

    companion object {
        val DEFAULT = ONE_MINUTE

        /** How far above the limit the helper's own ceiling is. */
        const val ROUTE_MARGIN_MS = 5_000L

        fun from(word: String?): BroadcastTimeLimit? = entries.find { it.word == word }
    }
}

/**
 * How loud the voice is made on the exterior speaker in a live broadcast: the three levels the assistant's own outside replies have
 * ([ExteriorVolume]), each meaning what suits the route.
 *
 * On the fast (media) route the car's own volume sets the loudness and the voice is not boosted by the platform (its compressor with make-up gain
 * rang the loop within a second), so a level is a plain gain on the voice: 0, 6 and 12 dB, never past what the chain's soft clip can take. On the
 * navigation route, whose output is too quiet to be heard unboosted, a level is the platform's loudness boost on the track as for the assistant's
 * replies, but in smaller steps (15, 30 and 45 dB against their 30, 45 and 60): the boost lifts what the microphone hears of the speaker just as
 * much as the voice, and on a route whose way round is half a second that is what rings.
 */
internal object BroadcastLoudness {
    val DEFAULT = ExteriorVolume.MEDIUM

    fun mediaGain(level: ExteriorVolume): Float = when (level) {
        ExteriorVolume.LOW -> 1.0f
        ExteriorVolume.MEDIUM -> 2.0f
        ExteriorVolume.HIGH -> 4.0f
    }

    fun boostMb(level: ExteriorVolume): Int = when (level) {
        ExteriorVolume.LOW -> 1_500
        ExteriorVolume.MEDIUM -> 3_000
        ExteriorVolume.HIGH -> 4_500
    }
}
