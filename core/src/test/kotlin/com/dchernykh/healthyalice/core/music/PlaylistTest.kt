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
        isLive: Boolean = false,
    ) = Playlist(titles.map { Track(it.toString(), "https://sound.example/$it", isLive) }, continues)

    private fun stations(titles: String) = playlist(titles, isLive = true)

    private fun Playlist.broke(times: Int) = List(times) { broke() }

    @Test
    fun aStationThatWasOnComesBackAndNoOtherOneTakesItsPlace() {
        val playlist = stations("ABC").apply { settled() }

        assertEquals(List(60) { OPEN_LATER } + OVER, playlist.broke(61))
        assertEquals("A", playlist.track.title)
    }

    /** A service that starts anew ends the connection politely, as the end of a recording does. */
    @Test
    fun aStationHasNoEnd() {
        val playlist = stations("AB").apply { settled() }
        assertEquals(OPEN_LATER to "A", playlist.ended() to playlist.track.title)

        assertEquals(OPEN to "B", stations("AB").run { ended() to track.title }, "it has not begun")
    }

    /** A radio that plays for days meets many breaks, and is given up after one long one only. */
    @Test
    fun aStationThatIsBackHasAllItsTriesAgain() {
        val playlist = stations("A").apply { settled() }
        repeat(3) {
            playlist.broke(59)
            playlist.settled()
        }

        assertEquals(List(60) { OPEN_LATER } + OVER, playlist.broke(61))
    }

    @Test
    fun whatWillNotBeginGivesWayToTheNextUntilEachHasBeenTried() {
        listOf(stations("ABC"), playlist("ABC"), playlist("ABC", continues = false)).forEach { playlist ->
            assertEquals(OPEN to "B", playlist.broke() to playlist.track.title)
            assertEquals(OPEN to "C", playlist.broke() to playlist.track.title)
            assertEquals(NOTHING_PLAYS, playlist.broke())
        }
    }

    @Test
    fun afterTheLastComesTheFirstEvenWhenTheLastIsOffTheAir() {
        val playlist = stations("ABC").apply { settled() }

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
        val stories = playlist("AB", continues = false).apply { settled() }
        val songs = playlist("AB").apply { settled() }

        assertEquals(OVER, stories.ended())
        assertEquals(OPEN to "B", songs.ended() to songs.track.title)
        assertEquals(OVER, songs.ended())
    }

    /** What breaks off in the middle is over: it would begin from the beginning. */
    @Test
    fun aRecordingThatBreaksOffIsNotPlayedAgain() {
        val stories = playlist("AB", continues = false).apply { settled() }
        val songs = playlist("AB").apply { settled() }

        assertEquals(OVER, stories.broke())
        assertEquals(OPEN to "B", songs.broke() to songs.track.title)
        assertEquals(OVER, songs.broke())
    }
}
