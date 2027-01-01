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
import kotlin.test.assertNotEquals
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
    fun whatTheServiceSaidWhenItRefusedIsShownAndNotSpoken() =
        runTest {
            val session = session()
            reply = Reply("It does not answer.", trouble = "400 no such model")
            session.ask("what time is it").join()

            assertEquals(
                Talk(Phase.IDLE, "what time is it", "It does not answer.", "400 no such model"),
                session.talk.value,
            )
            assertEquals(listOf("It does not answer."), said)

            reply = Reply("It is ten.")
            session.ask("what time is it").join()
            assertEquals("", session.talk.value.trouble, "the trouble is over")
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

    /** What may be going on when something happens. Half a second later it happens. */
    private val goingOn: Map<String, TestScope.(Session) -> Unit> =
        linkedMapOf(
            "nothing" to {},
            "called" to { it.hear("Alice", this) },
            "half a call" to { it.hearSoFar("la la alice") },
            "asked back" to {
                reply = Reply("For what time?")
                it.hear("Alice wake me", this)
                runCurrent()
                advanceTimeBy(5_400)
            },
            "thinking" to { it.hear("Alice tell me a tale", this) },
            "speaking" to {
                it.hear("Alice tell me a tale", this)
                runCurrent()
                advanceTimeBy(2_500)
            },
        )

    private val happens: Map<String, TestScope.(Session) -> Unit> =
        linkedMapOf(
            "the name and a question" to { it.hear("Alice what time is it", this) },
            "a question alone" to { it.hear("what time is it", this) },
            "a question begun before all that" to { it.hear("what time is it", beganMs = 900) },
            "the name alone" to { it.hear("Alice", this) },
            "the name, begun before all that" to { it.hear("Alice", beganMs = 900) },
            "the name and stop" to { it.hear("Alice stop", this) },
            "the button" to { it.call() },
            "quiet by hand" to { it.stop() },
            "a question typed in" to { it.ask("what time is it") },
            "a reminder" to { it.announce("Lucy's birthday?") },
        )

    /** What a person gets: an answer to the question, or what the assistant does now. */
    private fun outcome(
        before: TestScope.(Session) -> Unit,
        event: TestScope.(Session) -> Unit,
    ): String {
        var outcome = ""
        asked.clear()
        reply = Reply("It is ten.")
        runTest {
            val session = session()
            advanceTimeBy(1_000)
            before(session)
            runCurrent()
            advanceTimeBy(500)
            val was = session.talk.value
            val signalsBefore = signals
            event(session)
            runCurrent()
            val beeps = if (signals > signalsBefore) " with a beep" else ""
            outcome =
                when {
                    "what time is it" in asked -> "answers"
                    session.talk.value == was && was.phase > Phase.WAITING -> "goes on"
                    else -> session.phase.name.lowercase() + beeps
                }
            assertEquals(session.phase != Phase.IDLE, music.isHeld, "the music keeps silent while they talk")
            if (session.phase == Phase.IDLE) {
                session.hear("pass me the salt", this)
                runCurrent()
                assertFalse("pass me the salt" in asked, "with the talk over, nothing is obeyed without the name")
            }
            advanceUntilIdle()
            assertEquals(Phase.IDLE, session.phase, "whatever happens, the talk comes to its end")
        }
        return outcome
    }

    @Test
    fun whateverIsGoingOnAPersonGetsWhatTheyExpect() {
        val waits = "waiting with a beep"
        val expected =
            linkedMapOf(
                // nothing, called, half a call, asked back, thinking, speaking
                "the name and a question" to listOf("answers", "answers", "answers", "answers", "goes on", "goes on"),
                "a question alone" to listOf("idle", "answers", "idle", "answers", "goes on", "goes on"),
                "a question begun before all that" to
                    listOf("idle", "waiting", "idle", "waiting", "goes on", "goes on"),
                "the name alone" to listOf(waits, waits, waits, waits, "goes on", "goes on"),
                "the name, begun before all that" to listOf(waits, "waiting", waits, "waiting", "goes on", "goes on"),
                "the name and stop" to List(6) { "idle" },
                "the button" to List(6) { waits },
                "quiet by hand" to List(6) { "idle" },
                "a question typed in" to List(6) { "answers" },
                "a reminder" to List(4) { "speaking" } + listOf("goes on", "goes on"),
            )

        val got = happens.mapValues { (_, event) -> goingOn.values.map { outcome(it, event) } }

        assertEquals(expected.entries.joinToString("\n"), got.entries.joinToString("\n"))
    }

    @Test
    fun theMicrophonesBeginAnewAfterItsOwnVoiceAndAtTheButton() =
        runTest {
            val session = session()
            val first = session.take
            session.hearSoFar("la la alice")
            session.hear("la la alice what time is it", this)
            runCurrent()
            assertEquals(first, session.take, "the name is heard in the middle of a phrase that goes on")

            advanceUntilIdle()
            val afterItsVoice = session.take
            assertNotEquals(first, afterItsVoice)

            session.call()
            assertNotEquals(afterItsVoice, session.take, "music sang up to the button, and the owner speaks from there")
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
