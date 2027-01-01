package com.dchernykh.healthyalice.mobile.watch

import com.dchernykh.healthyalice.core.talk.Heard
import com.dchernykh.healthyalice.core.talk.Speaker
import com.dchernykh.healthyalice.core.watch.Frame
import com.dchernykh.healthyalice.core.watch.WatchLink
import com.dchernykh.healthyalice.core.watch.readSamples
import com.dchernykh.healthyalice.core.watch.write
import com.dchernykh.healthyalice.mobile.AssistantApp
import com.dchernykh.healthyalice.mobile.R
import com.dchernykh.healthyalice.mobile.hear.Words
import com.dchernykh.healthyalice.mobile.settings.Microphone
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.consumeEach
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.vosk.Model
import org.vosk.Recognizer
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** The phone's end of a question asked on the watch. */
class WatchListener : WearableListenerService() {
    private val app get() = application as AssistantApp

    /** Called on a thread of its own, one question at a time, which keeps the service for as long as it takes. */
    override fun onChannelOpened(channel: ChannelClient.Channel) {
        if (channel.path != WatchLink.TALK) return
        val channels = Wearable.getChannelClient(this)
        runBlocking {
            try {
                val sound = channels.getInputStream(channel).await()
                channels.getOutputStream(channel).await().use { out -> answer(sound, out) }
            } catch (_: IOException) {
                // The watch went out of reach, or its owner changed their mind.
            } catch (_: ApiException) {
                // The same, noticed by another part of the link.
            }
        }
    }

    private suspend fun answer(
        sound: InputStream,
        out: OutputStream,
    ) {
        if (Microphone.WATCH !in app.settings.choices.value.microphones) {
            out.write(Frame.Failed(app.spoken(R.string.watch_not_allowed)))
            return
        }
        val model =
            try {
                app.ears.model()
            } catch (_: IOException) {
                out.write(Frame.Failed(app.spoken(R.string.no_recognition)))
                return
            }
        val phrase = recognise(sound, model)
        when (val heard = app.attention.hearAddressed(phrase)) {
            Heard.NotForMe, Heard.Called -> out.write(Frame.Failed(app.spoken(R.string.nothing_heard)))
            Heard.Stop -> withContext(Dispatchers.Main) { app.session.stop() }
            is Heard.Command -> {
                out.write(Frame.Heard(phrase))
                withContext(Dispatchers.Main) { app.session.ask(heard.text, WatchSpeaker(out)).join() }
            }
        }
    }

    /** Reads until the first phrase ends, or the watch stops sending. */
    private fun recognise(
        sound: InputStream,
        model: Model,
    ): String =
        Recognizer(model, WatchLink.SAMPLE_RATE.toFloat()).use { recogniser ->
            val samples = ByteArray(WatchLink.SAMPLE_RATE / 5)
            var phrase = ""
            while (phrase.isEmpty()) {
                val count = sound.readSamples(samples)
                if (count < 0) return Words.of(recogniser.finalResult)
                if (recogniser.acceptWaveForm(samples, count)) phrase = Words.of(recogniser.result)
            }
            phrase
        }

    private inner class WatchSpeaker(
        private val out: OutputStream,
    ) : Speaker {
        override suspend fun say(text: String) {
            val isThere = withContext(Dispatchers.IO) { send(Frame.Answer(text)) }
            when {
                !isThere -> Unit
                !app.settings.choices.value.watchSpeaks -> app.voice.say(text)
                else -> synthesize(text)
            }
        }

        /**
         * The voice is made faster than the watch plays it. It waits in a queue of ours: were the engine to wait for
         * the watch, Android would drop what it cannot hand over.
         */
        private suspend fun synthesize(text: String) =
            coroutineScope {
                val sounds = Channel<Frame.Sound>(Channel.UNLIMITED)
                launch(Dispatchers.IO) { sounds.consumeEach(::send) }
                app.voice.synthesize(text) { rate, samples -> sounds.trySend(Frame.Sound(rate, samples)) }
                sounds.close()
            }

        /** False when the watch is gone: the answer was for its owner, and nobody else is to hear it. */
        private fun send(frame: Frame): Boolean =
            try {
                out.write(frame)
                true
            } catch (_: IOException) {
                false
            }
    }
}
