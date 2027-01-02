package com.dchernykh.healthyalice.mobile.speak

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.dchernykh.healthyalice.core.speech.Spoken
import com.dchernykh.healthyalice.core.talk.Voice
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * The phone's own text-to-speech in the harness's language.
 *
 * A phone without a voice for that language stays silent: the answers are still on the screen, which also says
 * what to install.
 */
class PhoneVoice(
    private val context: Context,
    private val language: Locale,
) : Voice {
    /** Null until the phone has answered. */
    private val mutableCanSpeak = MutableStateFlow<Boolean?>(null)
    val canSpeak: StateFlow<Boolean?> = mutableCanSpeak.asStateFlow()

    /** While a Bluetooth microphone is open, only the sound of a call reaches its speaker. */
    @Volatile
    var isInCall = false

    private val ids = AtomicInteger()
    private val waiting = ConcurrentHashMap<String, Waiting>()
    private var engine: TextToSpeech = connect()

    /** Looks for the voice once more: the owner may have just installed it. */
    fun lookAgain() {
        if (mutableCanSpeak.value == false) reconnect()
    }

    private fun reconnect() {
        mutableCanSpeak.value = null
        engine.shutdown()
        engine = connect()
    }

    private fun connect(): TextToSpeech {
        val connected =
            TextToSpeech(context) { status ->
                mutableCanSpeak.value =
                    status == TextToSpeech.SUCCESS &&
                    engine.setLanguage(language) >= TextToSpeech.LANG_AVAILABLE
            }
        connected.setOnUtteranceProgressListener(Listener())
        return connected
    }

    override suspend fun say(text: String) =
        speak(text) { piece, id ->
            engine.setAudioAttributes(attributes())
            engine.speak(piece, TextToSpeech.QUEUE_ADD, Bundle(), id)
        }

    /** Hands the sound over as it is made instead of playing it: 16-bit samples, one channel, and their rate. */
    suspend fun synthesize(
        text: String,
        onSound: (Int, ByteArray) -> Unit,
    ) {
        // The engine insists on a file, which nobody reads. It makes it itself, and on a full phone says no.
        val file = File(context.cacheDir, "voice")
        try {
            speak(text, onSound) { piece, id -> engine.synthesizeToFile(piece, Bundle(), file, id) }
        } finally {
            file.delete()
        }
    }

    override fun signal() {
        val stream = if (isInCall) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
        val tone = ToneGenerator(stream, SIGNAL_VOLUME)
        tone.startTone(ToneGenerator.TONE_PROP_BEEP)
        Handler(Looper.getMainLooper()).postDelayed(tone::release, SIGNAL_MS)
    }

    private suspend fun speak(
        text: String,
        onSound: (Int, ByteArray) -> Unit = { _, _ -> },
        start: (String, String) -> Int,
    ) = Spoken.pieces(text, TextToSpeech.getMaxSpeechInputLength()).forEach { piece ->
        if (!isTaken(piece, onSound, start)) {
            // The store has updated the engine: this link to it is dead for good, and a new one works.
            reconnect()
            isTaken(piece, onSound, start)
        }
    }

    /** Returns when the piece has been said, or at once with false when the engine does not take it. */
    private suspend fun isTaken(
        piece: String,
        onSound: (Int, ByteArray) -> Unit,
        start: (String, String) -> Int,
    ): Boolean =
        coroutineScope {
            if (withTimeoutOrNull(CONNECT_MS) { canSpeak.first { it != null } } != true) return@coroutineScope true
            val id = ids.incrementAndGet().toString()
            val guard = launch { noticeDeath(id) }
            val isTaken =
                suspendCancellableCoroutine { continuation ->
                    waiting[id] = Waiting(continuation, onSound)
                    continuation.invokeOnCancellation {
                        waiting.remove(id)
                        engine.stop()
                    }
                    if (start(piece, id) != TextToSpeech.SUCCESS) over(id, isTaken = false)
                }
            guard.cancel()
            isTaken
        }

    /** An engine that dies half way through a piece says nothing of it, and the assistant would speak for ever. */
    private suspend fun noticeDeath(id: String) {
        do delay(DEATH_CHECK_MS) while (engine.isSpeaking)
        // The last of the sound may still be on its way.
        delay(DEATH_CHECK_MS)
        over(id)
    }

    private fun over(
        id: String,
        isTaken: Boolean = true,
    ) {
        waiting.remove(id)?.continuation?.resume(isTaken)
    }

    private fun attributes() =
        AudioAttributes
            .Builder()
            .setUsage(if (isInCall) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private class Waiting(
        val continuation: CancellableContinuation<Boolean>,
        val onSound: (Int, ByteArray) -> Unit,
    ) {
        @Volatile
        var sampleRate = 0
    }

    private inner class Listener : UtteranceProgressListener() {
        override fun onStart(id: String) = Unit

        override fun onDone(id: String) = over(id)

        override fun onStop(
            id: String,
            interrupted: Boolean,
        ) = over(id)

        @Deprecated("Android still calls it on some engines")
        override fun onError(id: String) = over(id)

        override fun onError(
            id: String,
            errorCode: Int,
        ) = over(id)

        override fun onBeginSynthesis(
            id: String,
            sampleRateInHz: Int,
            audioFormat: Int,
            channelCount: Int,
        ) {
            waiting[id]?.sampleRate = sampleRateInHz
        }

        override fun onAudioAvailable(
            id: String,
            audio: ByteArray,
        ) {
            waiting[id]?.let { it.onSound(it.sampleRate, audio) }
        }
    }

    private companion object {
        const val SIGNAL_VOLUME = 60
        const val SIGNAL_MS = 300L
        const val CONNECT_MS = 10_000L
        const val DEATH_CHECK_MS = 2_000L
    }
}
