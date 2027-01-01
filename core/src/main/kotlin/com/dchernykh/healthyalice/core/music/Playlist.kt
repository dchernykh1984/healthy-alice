package com.dchernykh.healthyalice.core.music

/** What the player is to do next. */
enum class Turn {
    /** Open [Playlist.track]. */
    OPEN,

    /** The same, a little later: the network needs its time. */
    OPEN_LATER,

    OVER,

    /** Nothing of what was found will begin, and the owner has to hear of it. */
    NOTHING_PLAYS,
}

/** Which of the recordings or stations that were found is on, and what follows it. To sound is the player's part. */
class Playlist(
    private val tracks: List<Track>,
    private val continues: Boolean,
) {
    private var at = 0
    val track get() = tracks[at]

    /** Whether it has no end, as far as anyone can tell. Known once it has opened. */
    var isStation = false
        private set

    /** Whether anything has settled since the owner last asked. */
    private var hasSettled = false

    /** How many would not begin since then. */
    private var silent = 0
    private var triesLeft = TRIES

    fun opened(durationMs: Int) {
        isStation = durationMs <= 0
    }

    /** It has been on for a while: whatever was wrong before is over. */
    fun settled() {
        hasSettled = true
        triesLeft = TRIES
    }

    /** The owner wants another one. After the last comes the first again. Null when there is no other. */
    fun next(): Turn? {
        if (tracks.size == 1) return null
        hasSettled = false
        silent = 0
        return open((at + 1) % tracks.size)
    }

    fun ended(): Turn = if (continues && at < tracks.lastIndex) open(at + 1) else Turn.OVER

    /** It broke off, or would not begin. */
    fun broke(): Turn =
        when {
            // The network is gone for a moment, and with it all the other stations too.
            hasSettled && isStation -> if (triesLeft-- > 0) Turn.OPEN_LATER else Turn.OVER
            hasSettled -> ended()
            // One that is off the air gives way to the next, until each has been tried.
            ++silent < tracks.size -> open((at + 1) % tracks.size)
            else -> Turn.NOTHING_PLAYS
        }

    private fun open(index: Int): Turn {
        if (index != at) isStation = false
        at = index
        return Turn.OPEN
    }

    private companion object {
        /** With the ten seconds the player waits before each, ten minutes without the network. */
        const val TRIES = 60
    }
}
