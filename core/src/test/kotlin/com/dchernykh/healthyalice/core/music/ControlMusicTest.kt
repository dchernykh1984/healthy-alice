package com.dchernykh.healthyalice.core.music

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ControlMusicTest {
    private val music = WrittenMusic()

    private fun ask(action: String) = ControlMusic(music).run(JsonObject(mapOf("action" to JsonPrimitive(action))))

    @Test
    fun whatTheModelAsksForIsDone() {
        music.play(listOf(Track("Jazz", "https://radio.example/jazz")), continues = true)

        listOf("pause", "resume", "next", "stop").forEach { assertEquals("Done.", ask(it)) }

        assertEquals(listOf("pause", "resume", "next", "stop"), music.asked)
    }

    /** "Go on" after "stop": with "done" for an answer the owner is told so, and hears nothing. */
    @Test
    fun withNothingOnItSaysSo() {
        listOf("pause", "resume", "next", "stop").forEach { assertContains(ask(it), "nothing is on") }
        assertEquals(emptyList(), music.asked)
    }

    @Test
    fun whatCannotBeDoneIsSaid() {
        assertContains(ask("louder"), "choose one of")
        assertEquals(emptyList(), music.asked)
    }
}
