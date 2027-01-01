package com.dchernykh.healthyalice.core.music

/** One recording, or a radio station. */
data class Track(
    val title: String,
    val url: String,
    /** It never ends: when its sound does, the link to it is gone. */
    val isLive: Boolean = false,
)

/** What plays songs, radio and stories, one thing at a time. No call here waits for the sound. */
interface Music {
    /** Whether there is anything to go on with or to stop: what is on pause counts too. */
    val isOn: Boolean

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
