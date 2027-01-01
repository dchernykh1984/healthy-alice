package com.dchernykh.healthyalice.core.talk

import com.dchernykh.healthyalice.core.music.Track
import com.dchernykh.healthyalice.core.music.WrittenMusic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The model takes two seconds to think, and every answer three to say. */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionTest {
    private val music = WrittenMusic()
    private val asked = mutableListOf<String>()
    private val said = mutableListOf<String>()
    private var signals = 0
    private var reply = Reply("It is ten.")

    private fun TestScope.session() =
        Session(
            scope = this,
            attention = Attention(listOf("Alice"), listOf("stop")),
            answer = {
                asked += it
                delay(2_000)
                reply
            },
            voice =
                object : Voice {
                    override suspend fun say(text: String) {
                        delay(3_000)
                        said += text
                    }

                    override fun signal() {
                        signals++
                    }
                },
            music = music,
            clock = VirtualClock(this),
        )

    private fun Session.hear(
        phrase: String,
        scope: TestScope,
    ) = hear(phrase, scope.currentTime)

    private val Session.phase get() = talk.value.phase

    @Test
    fun aCommandIsAnsweredAloudWhileTheMusicHoldsItsBreath() =
        runTest {
            val session = session()
            session.hear("Alice what time is it", this)
            runCurrent()
            assertEquals(Talk(Phase.THINKING, "what time is it"), session.talk.value)
            assertTrue(music.isHeld)

            advanceTimeBy(2_500)
            assertEquals(Talk(Phase.SPEAKING, "what time is it", "It is ten."), session.talk.value)

            advanceUntilIdle()
            assertEquals(listOf("It is ten."), said)
            assertEquals(Phase.IDLE, session.phase)
            assertFalse(music.isHeld)
        }

    @Test
    fun twoMicrophonesThatHearTheSameAskOnce() =
        runTest {
            val session = session()
            session.hear("Alice what time is it", this)
            runCurrent()
            advanceTimeBy(300)
            session.hear("Alice what time is it", this)
            advanceUntilIdle()

            assertEquals(listOf("what time is it"), asked)
        }

    @Test
    fun theAssistantDoesNotObeyItsOwnVoice() =
        runTest {
            val session = session()
            reply = Reply("My name is Alice, play with me")
            session.hear("Alice who are you", this)
            runCurrent()
            advanceTimeBy(3_000)

            session.hearSoFar("my name is alice play")
            session.hear("my name is alice play with me", this)
            advanceUntilIdle()

            assertEquals(listOf("who are you"), asked)
            assertEquals(Phase.IDLE, session.phase)
        }

    @Test
    fun theBareNameIsSignalledAndThePhraseAfterItAnswered() =
        runTest {
            val session = session()
            session.hear("Alice", this)
            runCurrent()
            assertEquals(1, signals)
            assertEquals(Phase.WAITING, session.phase)

            advanceTimeBy(4_000)
            session.hear("what time is it", this)
            advanceUntilIdle()

            assertEquals(listOf("what time is it"), asked)
        }

    @Test
    fun whenNothingFollowsTheNameTheMusicGoesOn() =
        runTest {
            val session = session()
            session.hearSoFar("la la alice")
            assertTrue(music.isHeld)

            advanceTimeBy(8_500)
            assertEquals(Phase.IDLE, session.phase)
            assertFalse(music.isHeld)
        }

    @Test
    fun aNameTheRecogniserTookBackLetsTheMusicGoOnAtOnce() =
        runTest {
            val session = session()
            session.hearSoFar("alice")
            session.hear("a lease", this)

            assertEquals(Phase.IDLE, session.phase)
            assertEquals(emptyList(), asked)
        }

    @Test
    fun aQuestionIsAnsweredWithoutTheName() =
        runTest {
            val session = session()
            reply = Reply("For what time?")
            session.hear("Alice wake me", this)
            runCurrent()
            advanceTimeBy(5_400)
            assertEquals(Phase.WAITING, session.phase)
            assertTrue(music.isHeld)

            reply = Reply("I will.")
            session.hear("at seven", this)
            advanceUntilIdle()

            assertEquals(listOf("wake me", "at seven"), asked)
            assertEquals(listOf("For what time?", "I will."), said)
        }

    /** What is asked when somebody in the room speaks without the name right after something was [said]. */
    private fun overheardAfter(said: (Session) -> Job): List<String> {
        asked.clear()
        runTest {
            val session = session()
            said(session).join()
            session.hear("mum called about the money", this)
            advanceUntilIdle()
        }
        return asked - "wake me"
    }

    @Test
    fun onlyAQuestionOfTheModelToTheRoomIsAnsweredWithoutTheName() {
        reply = Reply("For what time?")
        assertEquals(listOf("mum called about the money"), overheardAfter { it.ask("wake me") })
        assertEquals(emptyList(), overheardAfter { it.ask("wake me", speaker = {}) }, "asked on the watch")
        assertEquals(emptyList(), overheardAfter { it.announce("Did you call Lucy?") }, "a reminder")

        reply = Reply("I cannot reach it. Is there internet?", trouble = "no such host")
        assertEquals(emptyList(), overheardAfter { it.ask("wake me") }, "an error")
    }

    @Test
    fun stopSilencesTheAnswerAndTheMusicBeforeThePhraseEnds() =
        runTest {
            val session = session()
            music.play(listOf(Track("Snow", "https://example.com/snow")), continues = true)
            session.hear("Alice tell me a tale", this)
            runCurrent()
            advanceTimeBy(3_000)
            session.hearSoFar("once upon a time alice stop")
            advanceUntilIdle()

            assertEquals(emptyList(), said)
            assertEquals(emptyList(), music.tracks)
            assertEquals(Phase.IDLE, session.phase)
        }

    @Test
    fun aQuestionTypedOrAskedOnTheWatchTakesTheFloorAndIsSaidThere() =
        runTest {
            val session = session()
            val onTheWatch = mutableListOf<String>()
            session.hear("Alice tell me a tale", this)
            runCurrent()
            advanceTimeBy(1_000)

            session.ask("what time is it", speaker = { onTheWatch += it }).join()

            assertEquals(listOf("tell me a tale", "what time is it"), asked)
            assertEquals(emptyList(), said)
            assertEquals(listOf("It is ten."), onTheWatch)
        }

    @Test
    fun aReminderWaitsForItsTurn() =
        runTest {
            val session = session()
            session.hear("Alice what time is it", this)
            runCurrent()
            session.announce("Lucy's birthday")
            advanceUntilIdle()

            assertEquals(listOf("It is ten.", "Lucy's birthday"), said)
            assertEquals(Phase.IDLE, session.phase)
        }

    @Test
    fun aButtonOpensTheWayLikeTheNameDoes() =
        runTest {
            val session = session()
            session.call()
            session.hear("what time is it", this)
            advanceUntilIdle()

            assertEquals(1, signals)
            assertEquals(listOf("what time is it"), asked)
        }
}

@OptIn(ExperimentalCoroutinesApi::class)
private class VirtualClock(
    private val scope: TestScope,
) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?) = this

    override fun instant(): Instant = Instant.ofEpochMilli(scope.currentTime)
}
