package com.dchernykh.healthyalice.core.music

import com.dchernykh.healthyalice.core.music.Turn.NOTHING_PLAYS
import com.dchernykh.healthyalice.core.music.Turn.OPEN
import com.dchernykh.healthyalice.core.music.Turn.OPEN_LATER
import com.dchernykh.healthyalice.core.music.Turn.OVER
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlaylistTest {
    private fun playlist(
        titles: String,
        continues: Boolean = true,
    ) = Playlist(titles.map { Track(it.toString(), "https://sound.example/$it") }, continues)

    private fun Playlist.isOn(durationMs: Int = STATION) {
        opened(durationMs)
        settled()
    }

    private fun Playlist.broke(times: Int) = List(times) { broke() }

    @Test
    fun aStationThatWasOnComesBackAndNoOtherOneTakesItsPlace() {
        val playlist = playlist("ABC").apply { isOn() }

        assertEquals(List(60) { OPEN_LATER } + OVER, playlist.broke(61))
        assertEquals("A", playlist.track.title)
    }

    /** A radio that plays for days meets many breaks, and is given up after one long one only. */
    @Test
    fun aStationThatIsBackHasAllItsTriesAgain() {
        val playlist = playlist("A").apply { isOn() }
        repeat(3) {
            playlist.broke(59)
            playlist.isOn()
        }

        assertEquals(List(60) { OPEN_LATER } + OVER, playlist.broke(61))
    }

    @Test
    fun whatWillNotBeginGivesWayToTheNextUntilEachHasBeenTried() {
        val playlist = playlist("ABC")

        assertEquals(OPEN to "B", playlist.broke() to playlist.track.title)
        // It answers, and breaks off at once.
        playlist.opened(STATION)
        assertEquals(OPEN to "C", playlist.broke() to playlist.track.title)
        assertEquals(NOTHING_PLAYS, playlist.broke())
    }

    @Test
    fun afterTheLastComesTheFirstEvenWhenTheLastIsOffTheAir() {
        val playlist = playlist("ABC").apply { isOn() }

        assertEquals(OPEN to "B", playlist.next() to playlist.track.title)
        assertEquals(OPEN to "C", playlist.next() to playlist.track.title)
        assertEquals(OPEN to "A", playlist.broke() to playlist.track.title)
        playlist.next()
        assertEquals(OPEN to "C", playlist.next() to playlist.track.title)
        assertEquals(OPEN to "A", playlist.next() to playlist.track.title)
    }

    @Test
    fun oneThatIsAloneHasNoNext() {
        assertNull(playlist("A").next())
    }

    @Test
    fun aRecordingIsFollowedByAnotherOnlyIfItWasAskedFor() {
        val stories = playlist("AB", continues = false).apply { isOn(RECORDING) }
        val songs = playlist("AB").apply { isOn(RECORDING) }

        assertEquals(OVER, stories.ended())
        assertEquals(OPEN to "B", songs.ended() to songs.track.title)
        assertEquals(OVER, songs.ended())
    }

    /** What breaks off in the middle is over: it would begin from the beginning. */
    @Test
    fun aRecordingThatBreaksOffIsNotPlayedAgain() {
        val stories = playlist("AB", continues = false).apply { isOn(RECORDING) }
        val songs = playlist("AB").apply { isOn(RECORDING) }

        assertEquals(OVER, stories.broke())
        assertEquals(OPEN to "B", songs.broke() to songs.track.title)
        assertEquals(OVER, songs.broke())
    }

    private companion object {
        const val STATION = -1
        const val RECORDING = 180_000
    }
}
