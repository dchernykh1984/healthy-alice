package com.dchernykh.healthyalice.core.watch

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.io.OutputStream

/**
 * Hands [Frame]s to a watch that may stop taking them without a word, as one does whose app Android has frozen.
 *
 * A thread stuck in a write does not notice being cancelled. So the write is done apart, in [scope], and whoever waits
 * for it is let go: the phone has others to answer.
 */
class FrameWriter(
    private val out: OutputStream,
    private val scope: CoroutineScope,
    private val patienceMs: Long = PATIENCE_MS,
) {
    private var last: Deferred<Boolean>? = null

    /** False when the watch is gone or takes nothing, and nothing more is worth writing. */
    suspend fun write(frame: Frame): Boolean {
        val writing =
            scope.async(Dispatchers.IO) {
                try {
                    out.write(frame)
                    true
                } catch (_: IOException) {
                    false
                }
            }
        last = writing
        return withTimeoutOrNull(patienceMs) { writing.await() } ?: false
    }

    /** Waits for the write that is still going on. False when it is stuck: only closing the channel ends it. */
    suspend fun finish(): Boolean = withTimeoutOrNull(patienceMs) { last?.join() ?: Unit } != null

    private companion object {
        /** The watch takes the sound as it plays it, and no frame plays for that long. */
        const val PATIENCE_MS = 15_000L
    }
}
