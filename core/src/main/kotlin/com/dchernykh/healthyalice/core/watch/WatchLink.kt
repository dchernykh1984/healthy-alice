package com.dchernykh.healthyalice.core.watch

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * What the watch and the phone agree on.
 *
 * One channel is one question. The watch sends bare sound until the phone has heard a whole phrase; the phone
 * sends [Frame]s back: what it heard, the answer in words, the answer as sound.
 */
object WatchLink {
    const val TALK = "/talk"

    /** What a phone with the assistant on it is known by; `res/values/wear.xml` of the phone app says it too. */
    const val PHONE = "assistant_phone"

    /** The phone hands the watch a newer version of the watch app. */
    const val UPDATE = "/update"

    /** Where the watch says which version it runs. */
    const val VERSION = "/version"
    const val VERSION_KEY = "version"

    /** What the watch sends: one channel of 16-bit samples, the low byte first. */
    const val SAMPLE_RATE = 16_000
}

sealed interface Frame {
    /** The phrase as it was recognised. The watch stops recording. */
    data class Heard(
        val text: String,
    ) : Frame

    data class Answer(
        val text: String,
    ) : Frame

    /** Nothing came of it, and why. */
    data class Failed(
        val text: String,
    ) : Frame

    /** A piece of the answer's sound: one channel of 16-bit samples at the rate the phone's voice speaks. */
    class Sound(
        val sampleRate: Int,
        val samples: ByteArray,
    ) : Frame
}

fun OutputStream.write(frame: Frame) {
    val (kind, bytes) =
        when (frame) {
            is Frame.Heard -> HEARD to frame.text.toByteArray()
            is Frame.Answer -> ANSWER to frame.text.toByteArray()
            is Frame.Failed -> FAILED to frame.text.toByteArray()
            is Frame.Sound ->
                SOUND to
                    ByteBuffer.allocate(Int.SIZE_BYTES).putInt(frame.sampleRate).array() + frame.samples
        }
    with(DataOutputStream(this)) {
        writeByte(kind)
        writeInt(bytes.size)
        write(bytes)
        flush()
    }
}

/** The next frame, or null when the phone has said all it had to. Throws [EOFException] when cut off half way. */
fun InputStream.readFrame(): Frame? {
    val kind = read()
    if (kind < 0) return null
    val input = DataInputStream(this)
    val bytes = ByteArray(input.readInt())
    input.readFully(bytes)
    return when (kind) {
        HEARD -> Frame.Heard(String(bytes))
        ANSWER -> Frame.Answer(String(bytes))
        FAILED -> Frame.Failed(String(bytes))
        SOUND -> Frame.Sound(ByteBuffer.wrap(bytes).int, bytes.copyOfRange(Int.SIZE_BYTES, bytes.size))
        // A newer phone may say more than this watch knows.
        else -> readFrame()
    }
}

/** What has come so far, but never half a sample. Returns how many bytes, or -1 at the end, as [read] does. */
fun InputStream.readSamples(into: ByteArray): Int {
    var count = read(into)
    while (count > 0 && count % Short.SIZE_BYTES != 0) {
        val more = read(into, count, 1)
        if (more < 0) return if (count > 1) count - 1 else -1
        count += more
    }
    return count
}

private const val HEARD = 1
private const val ANSWER = 2
private const val FAILED = 3
private const val SOUND = 4
