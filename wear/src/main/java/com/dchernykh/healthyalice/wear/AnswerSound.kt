package com.dchernykh.healthyalice.wear

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.dchernykh.healthyalice.core.watch.Frame
import java.io.Closeable

/** Plays the answer as it comes from the phone. */
class AnswerSound : Closeable {
    private var track: AudioTrack? = null

    /** Waits while the earlier sound plays: the watch holds no more than a second of it. */
    fun play(sound: Frame.Sound) {
        val current = track ?: open(sound.sampleRate).also { track = it }
        current.write(sound.samples, 0, sound.samples.size)
    }

    /**
     * Waits until the last of it has been heard. The track does not say when that is, but it takes silence in only
     * as fast as the sound goes out: once it is full of silence, the sound is over.
     */
    fun finish() {
        val current = track ?: return
        val piece = ShortArray(current.bufferSizeInFrames / PIECES + 1)
        repeat(PIECES) {
            if (Thread.interrupted()) throw InterruptedException()
            current.write(piece, 0, piece.size)
        }
    }

    override fun close() {
        track?.release()
        track = null
    }

    private fun open(sampleRate: Int): AudioTrack {
        val attributes =
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
        val format =
            AudioFormat
                .Builder()
                .setSampleRate(sampleRate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        return AudioTrack
            .Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(sampleRate * Short.SIZE_BYTES)
            .build()
            .apply { play() }
    }

    private companion object {
        /** How many times in a second the owner's "quiet" is looked for. */
        const val PIECES = 10
    }
}
