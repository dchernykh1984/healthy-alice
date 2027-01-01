package com.dchernykh.healthyalice.core.music

/** One recording, or a radio station that never ends. */
data class Track(
    val title: String,
    val url: String,
)

/** What plays songs, radio and stories, one thing at a time. No call here waits for the sound. */
interface Music {
    /** Replaces what was playing. With [continues], the next recording begins by itself when one ends. */
    fun play(
        tracks: List<Track>,
        continues: Boolean,
    )

    fun pause()

    fun resume()

    fun next()

    fun stop()

    /** Silent but not over, for as long as the owner speaks and the assistant answers. */
    fun hold(held: Boolean)
}
