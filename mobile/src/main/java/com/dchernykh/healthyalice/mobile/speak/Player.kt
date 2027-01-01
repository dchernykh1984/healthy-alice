package com.dchernykh.healthyalice.mobile.speak

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.dchernykh.healthyalice.core.music.Music
import com.dchernykh.healthyalice.core.music.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

/** Plays what the tools found. Called from any thread; everything happens on the main one. */
class Player(
    private val context: Context,
    /** Nothing of what was found can be played. */
    private val onNothingPlays: () -> Unit,
) : Music {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)

    private val mutablePlaying = MutableStateFlow<Track?>(null)

    /** What is on, paused or not. */
    val playing: StateFlow<Track?> = mutablePlaying.asStateFlow()
    override val isOn get() = playing.value != null

    private var tracks: List<Track> = emptyList()
    private var continues = false
    private var at = 0
    private var sounding: MediaPlayer? = null
    private var isReady = false

    /** Whether anything has sounded since the owner last asked: if nothing does, they have to hear why. */
    private var hasSounded = false

    /** Whether what is on has no end, as far as anyone can tell. Known once it has been opened. */
    private var isStation = false
    private var triesLeft = 0
    private val again = Runnable { open(at) }

    private var isPaused = false
    private var isHeld = false
    private var isInterrupted = false

    private val sound =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private val musicFocus =
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(sound)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(::onFocus, main)
            .build()

    /** Quiets other apps while the owner and the assistant talk. */
    private val talkFocus =
        AudioFocusRequest
            .Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build())
            .build()

    override fun play(
        tracks: List<Track>,
        continues: Boolean,
    ) = onMain {
        this.tracks = tracks
        this.continues = continues
        isStation = false
        hasSounded = false
        claimSound()
        open(0)
    }

    override fun pause() =
        onMain {
            isPaused = true
            soundOrNot()
        }

    override fun resume() =
        onMain {
            if (playing.value == null) return@onMain
            claimSound()
            soundOrNot()
        }

    /** After the last one comes the first again. One that is alone goes on as it is. */
    override fun next() =
        onMain {
            if (playing.value == null) return@onMain
            claimSound()
            if (tracks.size > 1) {
                hasSounded = false
                open((at + 1) % tracks.size)
            } else {
                soundOrNot()
            }
        }

    override fun stop() = onMain(::close)

    override fun hold(held: Boolean) =
        onMain {
            if (held == isHeld) return@onMain
            isHeld = held
            if (held) audio.requestAudioFocus(talkFocus) else audio.abandonAudioFocusRequest(talkFocus)
            soundOrNot()
        }

    /** The owner wants to hear it now, whatever has silenced it before. */
    private fun claimSound() {
        isPaused = false
        isInterrupted = false
        triesLeft = TRIES
        audio.requestAudioFocus(musicFocus)
    }

    private fun open(index: Int) {
        release()
        val track = tracks.getOrNull(index)
        if (track == null) {
            val wasAskedFor = tracks.isNotEmpty() && !hasSounded
            close()
            if (wasAskedFor) onNothingPlays()
            return
        }
        if (index != at) isStation = false
        at = index
        mutablePlaying.value = track
        val next = MediaPlayer()
        sounding = next
        next.setAudioAttributes(sound)
        next.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
        next.setOnPreparedListener {
            isReady = true
            isStation = next.duration <= 0
            soundOrNot()
        }
        next.setOnCompletionListener { if (continues) open(at + 1) else close() }
        next.setOnErrorListener { _, _, _ ->
            onBroken()
            true
        }
        try {
            next.setDataSource(track.url)
            next.prepareAsync()
        } catch (_: IOException) {
            onBroken()
        }
    }

    /** It broke off, or would not begin. */
    private fun onBroken() {
        when {
            // A station that has been on the air: the network is gone for a moment, and with it all the others too.
            isStation && triesLeft-- > 0 -> {
                release()
                main.postDelayed(again, TRY_AGAIN_MS)
            }
            // One that is off the air gives way to the next, until something sounds.
            !isStation && (continues || !hasSounded) -> open(at + 1)
            else -> close()
        }
    }

    private fun release() {
        main.removeCallbacks(again)
        sounding?.release()
        sounding = null
        isReady = false
    }

    private fun close() {
        release()
        mutablePlaying.value = null
        audio.abandonAudioFocusRequest(musicFocus)
        tracks = emptyList()
    }

    private fun soundOrNot() {
        val current = sounding?.takeIf { isReady } ?: return
        if (isPaused || isHeld || isInterrupted) {
            if (current.isPlaying) current.pause()
        } else {
            current.start()
            hasSounded = true
        }
    }

    private fun onFocus(change: Int) {
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> isInterrupted = false
            // Another app plays now, and for long. "Go on" brings ours back.
            AudioManager.AUDIOFOCUS_LOSS -> isPaused = true
            else -> isInterrupted = true
        }
        soundOrNot()
    }

    private fun onMain(action: () -> Unit) {
        main.post(action)
    }

    private companion object {
        const val TRY_AGAIN_MS = 10_000L

        /** Ten minutes without the network. */
        const val TRIES = 60
    }
}
