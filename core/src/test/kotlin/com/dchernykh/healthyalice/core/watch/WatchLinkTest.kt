package com.dchernykh.healthyalice.core.watch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class WatchLinkTest {
    private fun sent(vararg frames: Frame) =
        ByteArrayOutputStream().apply { frames.forEach { write(it) } }.toByteArray()

    @Test
    fun theWatchReadsWhatThePhoneSaid() {
        val sound = ByteArray(70_000) { (it % 251).toByte() }
        val input =
            sent(
                Frame.Heard("\u043a\u043e\u0442\u043e\u0440\u044b\u0439 \u0447\u0430\u0441"),
                Frame.Answer("Ten past nine"),
                Frame.Sound(24_000, sound),
                Frame.Failed(""),
            ).inputStream()

        assertEquals(Frame.Heard("\u043a\u043e\u0442\u043e\u0440\u044b\u0439 \u0447\u0430\u0441"), input.readFrame())
        assertEquals(Frame.Answer("Ten past nine"), input.readFrame())
        val heard = assertIs<Frame.Sound>(input.readFrame())
        assertEquals(24_000, heard.sampleRate)
        assertContentEquals(sound, heard.samples)
        assertEquals(Frame.Failed(""), input.readFrame())
        assertNull(input.readFrame(), "the end of the channel is the end of the answer")
    }

    @Test
    fun anAnswerCutOffByALostConnectionIsNotTakenForAWholeOne() {
        val whole = sent(Frame.Answer("Ten past nine"))

        assertFailsWith<EOFException> { ByteArrayInputStream(whole, 0, whole.size - 4).readFrame() }
    }

    @Test
    fun whatANewerPhoneSaysBesidesIsSkipped() {
        val unknown = byteArrayOf(99, 0, 0, 0, 2, 7, 7)

        assertEquals(Frame.Answer("Hi"), (unknown + sent(Frame.Answer("Hi"))).inputStream().readFrame())
    }
}
