package com.dchernykh.healthyalice.core.music

/** Music that is written down instead of played. */
class WrittenMusic : Music {
    var tracks: List<Track> = emptyList()
    var continues: Boolean? = null
    var isHeld = false
    val asked = mutableListOf<String>()
    override val isOn get() = tracks.isNotEmpty()

    override fun play(
        tracks: List<Track>,
        continues: Boolean,
    ) {
        this.tracks = tracks
        this.continues = continues
    }

    override fun pause() = written("pause")

    override fun resume() = written("resume")

    override fun next() = written("next")

    override fun stop() {
        tracks = emptyList()
        written("stop")
    }

    override fun hold(held: Boolean) {
        isHeld = held
    }

    private fun written(what: String) {
        asked += what
    }
}
