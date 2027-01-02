package com.dchernykh.healthyalice.core.watch

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FrameWriterTest {
    /** Takes nothing until the channel is closed, and the thread that writes is stuck. */
    private class FrozenWatch : OutputStream() {
        private val closed = CountDownLatch(1)

        override fun write(byte: Int) {
            closed.await()
            throw IOException("closed")
        }

        override fun close() = closed.countDown()
    }

    @Test
    fun theWatchGetsEveryFrameInTurn() =
        runBlocking {
            val out = ByteArrayOutputStream()
            val writer = FrameWriter(out, this)

            assertTrue(writer.write(Frame.Heard("what time is it")))
            assertTrue(writer.write(Frame.Answer("noon")))
            assertTrue(writer.finish())

            val sent = out.toByteArray().inputStream()
            assertEquals(Frame.Heard("what time is it"), sent.readFrame())
            assertEquals(Frame.Answer("noon"), sent.readFrame())
            assertNull(sent.readFrame())
        }

    @Test
    fun aWatchThatTakesNothingIsNotWaitedForForEver() =
        runBlocking {
            FrozenWatch().use { watch ->
                val writer = FrameWriter(watch, this, patienceMs = 20)

                assertFalse(writer.write(Frame.Answer("once upon a time")))
                assertFalse(writer.finish(), "and the channel has to be closed")
            }
        }

    @Test
    fun whoeverIsToldToStopDoesNotWaitForTheWatch() =
        runBlocking {
            FrozenWatch().use { watch ->
                val writer = FrameWriter(watch, this, patienceMs = 60_000)
                val saying = launch(start = CoroutineStart.UNDISPATCHED) { writer.write(Frame.Answer("a tale")) }

                withTimeout(5_000) { saying.cancelAndJoin() }
            }
        }

    @Test
    fun aWatchThatIsGoneIsToldFromOneThatTakesItsTime() =
        runBlocking {
            val gone =
                object : OutputStream() {
                    override fun write(byte: Int) = throw IOException("out of reach")
                }
            val writer = FrameWriter(gone, this)

            assertFalse(writer.write(Frame.Answer("noon")))
            assertTrue(writer.finish(), "nothing is stuck")
        }
}
