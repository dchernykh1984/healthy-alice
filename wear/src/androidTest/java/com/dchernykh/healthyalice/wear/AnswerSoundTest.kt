package com.dchernykh.healthyalice.wear

import android.os.SystemClock
import com.dchernykh.healthyalice.core.watch.Frame
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerSoundTest {
    /** The phone is not told when the watch falls silent, so the watch itself has to notice it. */
    @Test(timeout = 10_000)
    fun anAnswerIsOverWhenTheLastOfItHasBeenHeard() {
        val halfSecond = Frame.Sound(RATE, ByteArray(RATE / 2 * Short.SIZE_BYTES))
        AnswerSound().use { sound ->
            val beganMs = SystemClock.elapsedRealtime()
            repeat(3) { sound.play(halfSecond) }
            sound.finish()
            val tookMs = SystemClock.elapsedRealtime() - beganMs
            assertTrue("$tookMs ms for an answer of 1500", tookMs in 1_400..4_000)
        }
    }

    private companion object {
        const val RATE = 16_000
    }
}
