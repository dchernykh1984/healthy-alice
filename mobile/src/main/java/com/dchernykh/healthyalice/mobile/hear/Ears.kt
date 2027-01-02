package com.dchernykh.healthyalice.mobile.hear

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import com.dchernykh.healthyalice.core.speech.WrongModelException
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.settings.Microphone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.vosk.Model
import org.vosk.Recognizer
import java.io.IOException

/** Whether the assistant hears the room. */
sealed interface Hearing {
    data object Off : Hearing

    /** The neural network is on its way; this much of it is here. */
    data class Preparing(
        val percent: Int,
    ) : Hearing

    /** The microphones that give sound at this moment. With none the assistant is deaf. */
    data class On(
        val microphones: Set<Microphone>,
    ) : Hearing

    /** The neural network did not come. It is asked for again by itself. */
    data object Failed : Hearing

    /** What came is not what the harness names, and will not be until the harness is mended. */
    data object WrongModel : Hearing
}

/**
 * Listens to every microphone the owner ticked and turns what is said into words, all of it on the phone.
 *
 * The words go to the session and nowhere else: what is not meant for the assistant is forgotten there.
 */
class Ears(
    private val app: AssistantApp,
) {
    private val audio = app.getSystemService(AudioManager::class.java)
    private val mutableHearing = MutableStateFlow<Hearing>(Hearing.Off)
    val hearing: StateFlow<Hearing> = mutableHearing.asStateFlow()

    private val listening = Mutex()
    private val loading = Mutex()
    private var loaded: Model? = null

    /** The neural network, downloaded the first time it is needed. Throws [IOException] when it cannot be had. */
    suspend fun model(): Model =
        loading.withLock {
            loaded ?: withContext(Dispatchers.IO) {
                val before = hearing.value
                try {
                    app.speechModel.install { mutableHearing.value = Hearing.Preparing(it) }
                } finally {
                    mutableHearing.value = before
                }
                Model(app.speechModel.folder.path)
            }.also { loaded = it }
        }

    /** Listens until cancelled. Switched off and on again at once, it waits for the microphones to be let go first. */
    suspend fun listen() =
        listening.withLock {
            try {
                coroutineScope {
                    val model = patientModel()
                    mutableHearing.value = Hearing.On(emptySet())
                    app.settings.choices
                        .map { it.microphones - Microphone.WATCH }
                        .distinctUntilChanged()
                        .collectLatest { ticked ->
                            coroutineScope { ticked.forEach { launch(Dispatchers.IO) { listenTo(it, model) } } }
                        }
                }
            } finally {
                mutableHearing.value = Hearing.Off
            }
        }

    private suspend fun patientModel(): Model {
        while (true) {
            try {
                return model()
            } catch (_: WrongModelException) {
                mutableHearing.value = Hearing.WrongModel
                awaitCancellation()
            } catch (_: IOException) {
                mutableHearing.value = Hearing.Failed
                delay(MODEL_RETRY_MS)
            }
        }
    }

    /** A microphone comes and goes: a speaker is switched off, a call takes it away. */
    private suspend fun listenTo(
        microphone: Microphone,
        model: Model,
    ) {
        while (true) {
            if (microphone == Microphone.SPEAKER) waitForQuiet()
            try {
                open(microphone)?.let { hear(microphone, it, model) }
            } finally {
                gives(microphone, sound = false)
                if (microphone == Microphone.SPEAKER) hangUp()
            }
            delay(MICROPHONE_RETRY_MS)
        }
    }

    /** Ours or another app's. On Bluetooth it falls silent for as long as the speaker's microphone is open. */
    private val musicPlays get() = app.player.plays.value || audio.isMusicActive

    private suspend fun waitForQuiet() {
        // So does the assistant, when it speaks over music that has only made way for it.
        val isBusy = { musicPlays || app.session.isBusy }
        while (isBusy()) {
            // Between two songs it is quiet for a moment too.
            do delay(MICROPHONE_RETRY_MS) while (isBusy())
            delay(MICROPHONE_RETRY_MS)
        }
    }

    private suspend fun hear(
        microphone: Microphone,
        record: AudioRecord,
        model: Model,
    ) = try {
        Recognizer(model, SAMPLE_RATE.toFloat()).use { hear(microphone, record, it) }
    } finally {
        record.release()
    }

    // shortcut: silence goes through the neural network too; put a voice detector before it when the battery matters.
    private suspend fun hear(
        microphone: Microphone,
        record: AudioRecord,
        recogniser: Recognizer,
    ) {
        val samples = ShortArray(SAMPLE_RATE / 10)
        val phrase = Phrase()
        var take = app.session.take
        while (currentCoroutineContext().isActive) {
            val count = record.read(samples, 0, samples.size)
            val isNeeded = microphone != Microphone.SPEAKER || !musicPlays
            if (count <= 0 || !isNeeded || !isThere(record.preferredDevice)) break
            gives(microphone, sound = record.activeRecordingConfiguration?.isClientSilenced == false)
            if (take != app.session.take) {
                take = app.session.take
                recogniser.reset()
                phrase.forget()
            }
            val isOver = recogniser.acceptWaveForm(samples, count)
            val words = if (isOver) recogniser.result else recogniser.partialResult
            phrase.take(Words.of(words), isOver, System.currentTimeMillis())
        }
    }

    /** Hands a phrase over as it grows. */
    private inner class Phrase {
        private var soFar = ""
        private var beganMs = 0L

        fun forget() {
            soFar = ""
        }

        fun take(
            words: String,
            isOver: Boolean,
            nowMs: Long,
        ) {
            if (soFar.isEmpty()) beganMs = nowMs
            val began = beganMs
            if (words.isNotEmpty() && isOver) app.scope.launch { app.session.hear(words, began) }
            if (words.isNotEmpty() && !isOver && words != soFar) app.scope.launch { app.session.hearSoFar(words) }
            soFar = if (isOver) "" else words
        }
    }

    private fun gives(
        microphone: Microphone,
        sound: Boolean,
    ) = mutableHearing.update {
        if (it is Hearing.On) {
            Hearing.On(
                if (sound) it.microphones + microphone else it.microphones - microphone,
            )
        } else {
            it
        }
    }

    private suspend fun open(microphone: Microphone): AudioRecord? {
        val device =
            if (microphone == Microphone.SPEAKER) {
                callSpeaker()
            } else {
                input(AudioDeviceInfo.TYPE_BUILTIN_MIC)
            }
        return device?.let(::record)
    }

    /** A classic Bluetooth speaker gives its microphone away only in a call, and plays no good music meanwhile. */
    private suspend fun callSpeaker(): AudioDeviceInfo? {
        val speaker = audio.availableCommunicationDevices.firstOrNull { it.type in SPEAKERS } ?: return null
        if (!audio.setCommunicationDevice(speaker)) return null
        app.voice.isInCall = true
        withTimeoutOrNull(CALL_TIMEOUT_MS) { while (audio.communicationDevice?.id != speaker.id) delay(100) }
        return input(speaker.type)
    }

    private fun hangUp() {
        app.voice.isInCall = false
        audio.clearCommunicationDevice()
    }

    private fun input(type: Int) = audio.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type == type }

    /** When a speaker is switched off, Android goes on recording without a word, with the phone's own microphone. */
    private fun isThere(device: AudioDeviceInfo?) =
        audio.getDevices(AudioManager.GET_DEVICES_INPUTS).any { it.id == device?.id }

    // The service that runs this starts only with the permission.
    @SuppressLint("MissingPermission")
    private fun record(device: AudioDeviceInfo): AudioRecord? {
        val format =
            AudioFormat
                .Builder()
                .setSampleRate(SAMPLE_RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
        val record =
            try {
                AudioRecord
                    .Builder()
                    .setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(format)
                    // A second of sound, for the moments when the phone is busy.
                    .setBufferSizeInBytes(SAMPLE_RATE * Short.SIZE_BYTES)
                    .build()
            } catch (_: UnsupportedOperationException) {
                // The phone has no microphone to give at this moment.
                return null
            }
        record.preferredDevice = device
        record.startRecording()
        if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) return record
        record.release()
        return null
    }

    private companion object {
        const val SAMPLE_RATE = 16_000
        const val MODEL_RETRY_MS = 60_000L
        const val MICROPHONE_RETRY_MS = 2_000L
        const val CALL_TIMEOUT_MS = 5_000L
        val SPEAKERS =
            setOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
            )
    }
}
