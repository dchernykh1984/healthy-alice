package com.dchernykh.healthyalice.core.watch

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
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

    /** A link that hands bytes over in pieces of these lengths. */
    private class Pieces(
        private val bytes: ByteArray,
        vararg lengths: Int,
    ) : InputStream() {
        private val lengths = ArrayDeque(lengths.toList())
        private var at = 0

        override fun read(): Int = throw UnsupportedOperationException()

        override fun read(
            into: ByteArray,
            offset: Int,
            length: Int,
        ): Int {
            if (at == bytes.size) return -1
            val count = minOf(lengths.removeFirstOrNull() ?: length, length, bytes.size - at)
            bytes.copyInto(into, offset, at, at + count)
            at += count
            return count
        }
    }

    @Test
    fun aSampleTheLinkCutInTwoIsPutTogether() {
        fun heard(
            sound: ByteArray,
            vararg lengths: Int,
        ): ByteArray {
            val link = Pieces(sound, *lengths)
            val heard = ByteArrayOutputStream()
            val samples = ByteArray(4)
            while (true) {
                val count = link.readSamples(samples)
                if (count < 0) return heard.toByteArray()
                assertEquals(0, count % 2, "half a sample turns all that follows into noise")
                heard.write(samples, 0, count)
            }
        }

        val sound = ByteArray(10) { it.toByte() }
        assertContentEquals(sound, heard(sound, 3, 1, 1, 1, 4))
        assertContentEquals(sound, heard(sound, 4, 1, 2, 1))
        assertContentEquals(sound.copyOf(8), heard(sound.copyOf(9), 4, 3), "the watch went away in the middle of one")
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
