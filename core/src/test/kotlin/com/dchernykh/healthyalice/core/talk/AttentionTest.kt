package com.dchernykh.healthyalice.core.talk

import com.dchernykh.healthyalice.core.talk.Heard.Called
import com.dchernykh.healthyalice.core.talk.Heard.Command
import com.dchernykh.healthyalice.core.talk.Heard.NotForMe
import com.dchernykh.healthyalice.core.talk.Heard.Stop
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AttentionTest {
    private val attention = Attention(names = listOf("Alice", "Hey Ellis"), stopWords = listOf("stop", "be quiet"))

    /** Phrases end when a person pauses, which is never on a round second. */
    private val now = 1_798_821_613_417L

    @Test
    fun onlyWhatFollowsTheNameIsACommand() {
        assertEquals(Command("play something calm"), attention.hear("Alice, play something calm!", now))
        assertEquals(Command("what time is it"), attention.hear("so I told her hey ellis what time is it", now))
    }

    @Test
    fun peopleTalkingAmongThemselvesAreLeftAlone() {
        assertEquals(NotForMe, attention.hear("we should stop for bread", now))
        assertEquals(NotForMe, attention.hear("the malice of it", now), "a name inside another word is not a name")
        assertEquals(NotForMe, attention.hear("ellis was there", now), "half of a name of two words is not a name")
        assertEquals(NotForMe, attention.hear("", now))
    }

    @Test
    fun theNameAloneOpensTheWayForOnePhraseWithoutIt() {
        assertEquals(Called, attention.hear("Alice", now))
        assertEquals(Command("play something calm"), attention.hear("play something calm", now + 3_211))
        assertEquals(NotForMe, attention.hear("and pass me the salt", now + 5_870))
    }

    @Test
    fun theWayClosesByItselfWhenNothingIsSaid() {
        attention.hear("Alice", now)

        assertEquals(NotForMe, attention.hear("pass me the salt", now + 8_001))
    }

    @Test
    fun anAnswerThatBeganInTimeIsHeardToItsEnd() {
        attention.waitForAnswer(now)

        assertEquals(Command("a very long one"), attention.hear("a very long one", now + 9_500, now + 7_100))
        assertEquals(NotForMe, attention.hear("pass me the salt", now + 12_300, now + 10_900))
    }

    @Test
    fun whatWasBeingSaidBeforeTheCallIsNoAnswerToIt() {
        attention.waitForAnswer(now)

        assertEquals(NotForMe, attention.hear("pass me the salt", now + 900, now - 1_400))
        assertEquals(NotForMe, attention.hear("Alice", now + 950, now - 700), "another microphone heard the same call")
        assertEquals(Command("what time is it"), attention.hear("what time is it", now + 3_100, now + 1_900))
    }

    @Test
    fun onceTheTalkIsOverTheNameIsNeededAgain() {
        attention.waitForAnswer(now)
        attention.stopWaiting()

        assertEquals(NotForMe, attention.hear("pass me the salt", now + 900))
    }

    @Test
    fun theNameAndAStopWordAreNoticedBeforeAPhraseEnds() {
        assertTrue(attention.isCalledIn("la la la alice what"))
        assertFalse(attention.isCalledIn("la la la malice"))

        assertTrue(attention.isStop("la la la alice be quiet"))
        assertFalse(attention.isStop("alice"))
        assertFalse(attention.isStop("la la stop"), "a song may well say it")
    }

    @Test
    fun aQuestionOfTheAssistantIsAnsweredWithoutTheName() {
        attention.waitForAnswer(now)

        assertEquals(Command("the second one"), attention.hear("the second one", now + 2_640))
    }

    @Test
    fun silenceWhileWaitingDoesNotUseTheChanceUp() {
        attention.waitForAnswer(now)

        assertEquals(NotForMe, attention.hear("", now + 900))
        assertEquals(Command("yes"), attention.hear("yes", now + 2_640))
    }

    @Test
    fun aStopWordNeedsTheNameAndNothingElse() {
        assertEquals(Stop, attention.hear("Alice stop", now))
        assertEquals(Stop, attention.hear("Alice, be quiet", now))
        assertEquals(Command("stop at the third song"), attention.hear("Alice stop at the third song", now))
        assertEquals(NotForMe, attention.hear("stop", now))
    }

    @Test
    fun theNameSaidAgainIsStillTheName() {
        for (phrase in listOf("Alice, Alice, stop", "Alice play this, Alice stop", "la la Alice la Alice be quiet")) {
            assertTrue(attention.isStop(phrase), phrase)
            assertEquals(Stop, attention.hear(phrase, now), phrase)
        }
        assertEquals(Called, attention.hear("Alice! Alice!", now))
        assertEquals(Command("what time is it"), attention.hear("Alice, hey Ellis, what time is it", now))
        assertEquals(Command("play a song about alice"), attention.hear("Alice, play a song about Alice", now))
        assertFalse(attention.isStop("alice stop at the third alice"))
        assertEquals(Stop, attention.hearAddressed("Alice Alice stop"))
    }

    @Test
    fun aMicrophoneOpenedByHandNeedsNoNameButTakesIt() {
        assertEquals(Command("what time is it"), attention.hearAddressed("what time is it"))
        assertEquals(Command("what time is it"), attention.hearAddressed("Alice what time is it"))
        assertEquals(Stop, attention.hearAddressed("stop"))
        assertEquals(Called, attention.hearAddressed(" "))
    }

    @Test
    fun lettersOfAnyAlphabetAreCompared() {
        // The recogniser writes U+0435 where the owner typed U+0451, and both are the same word said aloud.
        val semyon = "\u0421\u0435\u043c\u0451\u043d"
        val heard = "\u0441\u0435\u043c\u0435\u043d \u0441\u0442\u043e\u043f"

        assertEquals(Stop, Attention(listOf(semyon), listOf("\u0441\u0442\u043e\u043f")).hear(heard, now))
    }
}
