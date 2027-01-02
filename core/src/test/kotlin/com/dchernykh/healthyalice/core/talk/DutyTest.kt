package com.dchernykh.healthyalice.core.talk

import kotlin.test.Test
import kotlin.test.assertEquals

class DutyTest {
    private val asked = mutableListOf<Boolean>()

    private fun duty(
        listen: Boolean,
        play: Boolean,
        mayListen: Boolean = true,
        mayPlay: Boolean = true,
    ): Duty {
        asked.clear()
        return dutyOf(listen, play) { listens ->
            asked += listens
            if (listens) mayListen else mayPlay
        }
    }

    @Test
    fun itGoesOnWhileThereIsSomethingToHearOrToPlay() {
        val listens = Duty(listens = true, asksForTap = false, goesOn = true)
        assertEquals(listens, duty(listen = true, play = false))
        assertEquals(listens, duty(listen = true, play = true))

        assertEquals(Duty(listens = false, asksForTap = false, goesOn = true), duty(listen = false, play = true))
        assertEquals(Duty(listens = false, asksForTap = false, goesOn = false), duty(listen = false, play = false))
    }

    /** After a restart of the phone Android refuses the microphone, and music asked for on the watch needs none. */
    @Test
    fun musicGoesOnWithoutTheMicrophone() {
        val deaf = Duty(listens = false, asksForTap = true, goesOn = true)
        assertEquals(deaf, duty(listen = true, play = true, mayListen = false))

        assertEquals(deaf.copy(goesOn = false), duty(listen = true, play = false, mayListen = false))
    }

    @Test
    fun whatAndroidRefusesAltogetherIsOver() {
        for (listen in listOf(true, false)) {
            for (play in listOf(true, false)) {
                val over = Duty(listens = false, asksForTap = listen, goesOn = false)
                assertEquals(over, duty(listen, play, mayListen = false, mayPlay = false))
            }
        }
    }

    /** Android closes an app whose service ends before it has come forward. */
    @Test
    fun itComesForwardBeforeItEndsAndWithoutTheMicrophoneWhenNobodyWantsIt() {
        duty(listen = false, play = false)
        assertEquals(listOf(false), asked)

        duty(listen = true, play = false, mayListen = false)
        assertEquals(listOf(true, false), asked)
    }
}
