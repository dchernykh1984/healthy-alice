package com.dchernykh.healthyalice.wear

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.dchernykh.healthyalice.core.watch.Frame
import com.dchernykh.healthyalice.core.watch.WatchLink
import com.dchernykh.healthyalice.core.watch.readFrame
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

enum class Step { IDLE, CONNECTING, LISTENING, THINKING, SPEAKING }

/** What the screen shows. */
data class Asked(
    val step: Step = Step.IDLE,
    val heard: String = "",
    val answer: String = "",
    /** A text of this app, when no phone is there to say what went wrong. */
    val trouble: Int? = null,
)

/** Sends what is said into the watch to the phone, and plays what the phone answers. Everything is decided there. */
class Question(
    private val context: Context,
) {
    private val mutableState = MutableStateFlow(Asked())
    val state: StateFlow<Asked> = mutableState.asStateFlow()

    /**
     * Returns when the answer has been heard. Cancelling it takes the question back; once the phone is at work on
     * it, only the answer is taken back.
     */
    suspend fun ask() {
        mutableState.value = Asked(Step.CONNECTING)
        try {
            talk()
        } catch (_: ApiException) {
            phoneIsLost()
        } catch (_: IOException) {
            phoneIsLost()
        } finally {
            mutableState.update { it.copy(step = Step.IDLE) }
        }
    }

    /** After two refusals Android asks the owner no more, and the button would do nothing without a word. */
    fun refused() {
        mutableState.value = Asked(trouble = R.string.microphone_refused)
    }

    /** A question that was taken back ends with a broken link too, and that is no trouble. */
    private suspend fun phoneIsLost() {
        if (currentCoroutineContext().isActive) mutableState.value = Asked(trouble = R.string.phone_lost)
    }

    private suspend fun talk() {
        val phone = phone()
        if (phone == null) {
            mutableState.value = Asked(trouble = R.string.no_phone)
            return
        }
        val channels = Wearable.getChannelClient(context)
        val channel = channels.openChannel(phone, WatchLink.TALK).await()
        coroutineScope {
            // Whoever reads from the channel does not notice being cancelled; they notice it being closed.
            val closing =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        withContext(NonCancellable) { channels.close(channel).await() }
                    }
                }
            val sound = channels.getOutputStream(channel).await()
            val frames = channels.getInputStream(channel).await()
            val recording = launch(Dispatchers.IO) { sound.use { record(it) } }
            withContext(Dispatchers.IO) { listenTo(frames, recording) }
            recording.cancel()
            closing.cancel()
        }
    }

    private suspend fun phone(): String? =
        Wearable
            .getCapabilityClient(context)
            .getCapability(WatchLink.PHONE, CapabilityClient.FILTER_REACHABLE)
            .await()
            .nodes
            .run { firstOrNull { it.isNearby } ?: firstOrNull() }
            ?.id

    // The screen asks for the permission before it asks anything else.
    @SuppressLint("MissingPermission")
    private suspend fun record(phone: OutputStream) =
        coroutineScope {
            val bufferBytes = WatchLink.SAMPLE_RATE * Short.SIZE_BYTES
            val record =
                AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    WatchLink.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes,
                )
            try {
                record.startRecording()
                mutableState.update { it.copy(step = Step.LISTENING) }
                val samples = ByteArray(bufferBytes / 10)
                var left = LONGEST_SECONDS * 10
                while (isActive && left-- > 0) {
                    val count = record.read(samples, 0, samples.size)
                    if (count <= 0) break
                    phone.write(samples, 0, count)
                }
            } finally {
                record.release()
            }
        }

    private suspend fun listenTo(
        frames: InputStream,
        recording: Job,
    ) = AnswerSound().use { sound ->
        while (true) {
            val frame = runInterruptible { frames.readFrame() } ?: break
            recording.cancel()
            when (frame) {
                is Frame.Heard -> mutableState.value = Asked(Step.THINKING, heard = frame.text)
                is Frame.Answer -> mutableState.update { it.copy(step = Step.SPEAKING, answer = frame.text) }
                is Frame.Failed -> mutableState.update { it.copy(step = Step.IDLE, answer = frame.text) }
                is Frame.Sound -> runInterruptible { sound.play(frame) }
            }
        }
        runInterruptible { sound.finish() }
    }

    private companion object {
        /** Nobody asks for longer, and a noisy street would never let the phrase end. */
        const val LONGEST_SECONDS = 15
    }
}
